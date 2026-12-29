package com.cun.ecommerce.identity.internal.persistence;

import com.cun.ecommerce.identity.internal.domain.Address;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The table address. Every statement names the owner, so the address of somebody else is the same as a missing one. Changes need
 * the lock of the account ({@link AccountSecurity#lock}): without it, two of them could both count 19 or both set a default.
 */
@Repository
@Transactional(propagation = Propagation.MANDATORY)
public class Addresses {

    private final JdbcClient sql;

    Addresses(JdbcClient sql) {
        this.sql = sql;
    }

    /** The default first, then the newest. The ID decides between two of the same moment, so the order is always the same. */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public List<Address> of(UUID owner) {
        return sql.sql("""
                        SELECT id, recipient, phone, province, ward, street, is_default FROM address
                         WHERE user_id = :owner
                         ORDER BY is_default DESC, created_at DESC, id DESC""")
                .param("owner", owner)
                .query((row, number) -> new Address(
                        row.getObject("id", UUID.class),
                        new Address.Content(
                                row.getString("recipient"),
                                row.getString("phone"),
                                row.getString("province"),
                                row.getString("ward"),
                                row.getString("street"),
                                row.getBoolean("is_default"))))
                .list();
    }

    public int count(UUID owner) {
        return sql.sql("SELECT count(*) FROM address WHERE user_id = :owner")
                .param("owner", owner)
                .query(Integer.class)
                .single();
    }

    /** Before another address becomes the default, because the index allows only one at any moment. */
    public void clearDefault(UUID owner) {
        sql.sql("UPDATE address SET is_default = false, updated_at = now() WHERE user_id = :owner AND is_default")
                .param("owner", owner)
                .update();
    }

    public UUID add(UUID owner, Address.Content content) {
        return with(content, """
                        INSERT INTO address (user_id, recipient, phone, province, ward, street, is_default)
                        VALUES (:owner, :recipient, :phone, :province, :ward, :street, :isDefault)
                        RETURNING id""").param("owner", owner).query(UUID.class).single();
    }

    /** Empty if this owner has no such address. */
    public Optional<Address> replace(UUID owner, UUID id, Address.Content content) {
        return with(content, """
                        UPDATE address
                           SET recipient = :recipient, phone = :phone, province = :province, ward = :ward, street = :street,
                               is_default = :isDefault, updated_at = now()
                         WHERE id = :id AND user_id = :owner
                        RETURNING id""")
                .param("owner", owner)
                .param("id", id)
                .query(UUID.class)
                .optional()
                .map(changed -> new Address(changed, content));
    }

    /** False if this owner has no such address. */
    public boolean delete(UUID owner, UUID id) {
        return sql.sql("DELETE FROM address WHERE id = :id AND user_id = :owner")
                        .param("id", id)
                        .param("owner", owner)
                        .update()
                == 1;
    }

    private JdbcClient.StatementSpec with(Address.Content content, String statement) {
        return sql.sql(statement)
                .param("recipient", content.recipient())
                .param("phone", content.phone())
                .param("province", content.province())
                .param("ward", content.ward())
                .param("street", content.street())
                .param("isDefault", content.isDefault());
    }
}
