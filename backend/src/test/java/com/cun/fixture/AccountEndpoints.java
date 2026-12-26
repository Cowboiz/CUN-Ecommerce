package com.cun.fixture;

import com.cun.ecommerce.identity.internal.domain.Role;
import com.cun.ecommerce.identity.internal.domain.UserAccount;
import com.cun.ecommerce.identity.internal.persistence.UserAccountRepository;
import java.util.Collections;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Store personal data without any check, so that the database refuses it. Only in tests, behind {@link ErrorEndpoints}. */
@RestController
public class AccountEndpoints {

    public record Input(String email, String passwordHash, String displayName) {}

    private final UserAccountRepository accounts;
    private final JdbcTemplate sql;

    AccountEndpoints(UserAccountRepository accounts, JdbcTemplate sql) {
        this.accounts = accounts;
        this.sql = sql;
    }

    @PostMapping("/test/accounts")
    void save(@RequestBody Input input) {
        accounts.insert(new UserAccount(input.email(), input.passwordHash(), input.displayName(), Role.CUSTOMER));
    }

    /** The driver describes a failed batch in its own words. This logs them, which the application itself never does. */
    @PostMapping("/test/accounts/batch")
    void batch(@RequestBody Input input) {
        var row = new Object[] {input.email(), input.passwordHash(), input.displayName()};
        try {
            sql.batchUpdate(
                    "INSERT INTO user_account (id, email, password_hash, display_name) VALUES (uuidv7(), ?, ?, ?)",
                    Collections.nCopies(2, row));
        } catch (RuntimeException error) {
            LoggerFactory.getLogger(AccountEndpoints.class).warn("Careless log", error);
            throw error;
        }
    }

    /** The mistake that no setting covers: the input becomes a wrong type inside the database. */
    @PostMapping("/test/accounts/cast")
    void cast(@RequestBody Input input) {
        sql.queryForList("SELECT CAST(CAST(? AS text) AS uuid)", input.email());
    }
}
