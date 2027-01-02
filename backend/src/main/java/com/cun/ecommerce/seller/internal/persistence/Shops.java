package com.cun.ecommerce.seller.internal.persistence;

import com.cun.ecommerce.seller.internal.domain.NameReview;
import com.cun.ecommerce.seller.internal.domain.Shop;
import com.cun.ecommerce.seller.internal.domain.ShopStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The tables shop and shop_history. Every statement for an owner names the owner. */
@Repository
@Transactional(propagation = Propagation.MANDATORY)
public class Shops {

    private static final String COLUMNS =
            "id, slug, name, description, status, decision_reason, proposed_name, name_review, name_review_reason,"
                    + " review_revision, version";

    private final JdbcClient sql;

    Shops(JdbcClient sql) {
        this.sql = sql;
    }

    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Optional<Shop> of(UUID owner) {
        return sql.sql("SELECT " + COLUMNS + " FROM shop WHERE owner_user_id = :owner")
                .param("owner", owner)
                .query(Shops::shop)
                .optional();
    }

    /**
     * Waits for every other change of this shop and returns it as it is then. NO KEY: a row that refers to the shop does not
     * have to wait. Without a shop, nothing is locked.
     */
    public Optional<Shop> lock(UUID owner) {
        return sql.sql("SELECT " + COLUMNS + " FROM shop WHERE owner_user_id = :owner FOR NO KEY UPDATE")
                .param("owner", owner)
                .query(Shops::shop)
                .optional();
    }

    /**
     * Empty if the owner has a shop or the slug is taken. Waits for a transaction that has just added such a row. Not an error
     * of the database: after one, PostgreSQL would refuse every other statement of the transaction.
     */
    public Optional<Shop> add(UUID owner, String slug, String name, String description) {
        return sql.sql("""
                        INSERT INTO shop (owner_user_id, slug, name, description)
                        VALUES (:owner, :slug, :name, :description)
                        ON CONFLICT DO NOTHING
                        RETURNING\s""" + COLUMNS)
                .param("owner", owner)
                .param("slug", slug)
                .param("name", name)
                .param("description", description)
                .query(Shops::shop)
                .optional();
    }

    /** A rejected shop waits again, with the next revision. The slug stays. */
    public Shop applyAgain(UUID owner, String name, String description) {
        return sql.sql("""
                        UPDATE shop
                           SET name = :name, description = :description, status = 'PENDING', decision_reason = NULL,
                               review_revision = review_revision + 1, version = version + 1, updated_at = now()
                         WHERE owner_user_id = :owner AND status = 'REJECTED'
                        RETURNING\s""" + COLUMNS)
                .param("owner", owner)
                .param("name", name)
                .param("description", description)
                .query(Shops::shop)
                .single();
    }

    /** @param before null for the first application */
    public void recordApplication(Shop shop, ShopStatus before, UUID owner) {
        sql.sql("""
                        INSERT INTO shop_history (shop_id, action, from_status, to_status, review_revision, name, actor_id)
                        VALUES (:shop, 'APPLIED', :before, :after, :revision, :name, :actor)""")
                .param("shop", shop.id())
                .param("before", before == null ? null : before.name())
                .param("after", shop.status().name())
                .param("revision", shop.reviewRevision())
                .param("name", shop.name())
                .param("actor", owner)
                .update();
    }

    private static Shop shop(ResultSet row, int number) throws SQLException {
        var nameReview = row.getString("name_review");
        return new Shop(
                row.getObject("id", UUID.class),
                row.getString("slug"),
                row.getString("name"),
                row.getString("description"),
                ShopStatus.valueOf(row.getString("status")),
                row.getString("decision_reason"),
                row.getString("proposed_name"),
                nameReview == null ? null : NameReview.valueOf(nameReview),
                row.getString("name_review_reason"),
                row.getInt("review_revision"),
                row.getLong("version"));
    }
}
