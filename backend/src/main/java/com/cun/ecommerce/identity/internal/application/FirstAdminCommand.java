package com.cun.ecommerce.identity.internal.application;

import com.cun.ecommerce.common.LoggableException;
import com.cun.ecommerce.identity.internal.domain.AccountStatus;
import com.cun.ecommerce.identity.internal.domain.UserAccount;
import com.cun.ecommerce.identity.internal.persistence.AccountSecurity;
import com.cun.ecommerce.identity.internal.persistence.UserAccountRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.InstantSource;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.boot.autoconfigure.condition.ConditionalOnNotWebApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Makes an existing account the first ADMIN: {@code --cun.command=grant-first-admin}. Addresses are not verified at the
 * registration, so the operator proves both: the password shows control of the account, the code control of the mailbox.
 *
 * <p>Never part of the running web application, also if somebody sets the property there.
 */
@Component
@ConditionalOnNotWebApplication
@ConditionalOnProperty(name = "cun.command", havingValue = "grant-first-admin")
class FirstAdminCommand implements ApplicationRunner, ExitCodeGenerator {

    /** RL-8: wrong passwords and codes together. */
    static final int MISTAKES = 3;

    static final Duration CODE_VALIDITY = Duration.ofMinutes(10);
    static final String CONFIRMATION = "GRANT ADMIN";

    private static final Logger log = LoggerFactory.getLogger(FirstAdminCommand.class);

    private final UserAccountRepository accounts;
    private final AccountSecurity security;
    private final AccountChanges changes;
    private final PasswordHasher passwords;
    private final EmailSender emails;
    private final Environment environment;
    private boolean granted;

    FirstAdminCommand(
            UserAccountRepository accounts,
            AccountSecurity security,
            AccountChanges changes,
            PasswordHasher passwords,
            EmailSender emails,
            Environment environment) {
        this.accounts = accounts;
        this.security = security;
        this.changes = changes;
        this.passwords = passwords;
        this.emails = emails;
        this.environment = environment;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        // Null if input or output is a file or a pipe. A password from there would be stored somewhere.
        var console = System.console();
        if (console == null) {
            System.err.println("This command needs an interactive terminal. Nothing was changed.");
            return;
        }
        granted = grant(Terminal.of(console), InstantSource.system());
    }

    @Override
    public int getExitCode() {
        return granted ? 0 : 1;
    }

    /** Changes nothing before its last step. */
    boolean grant(Terminal terminal, InstantSource clock) {
        try {
            var problem = tryToGrant(terminal, clock);
            terminal.say(problem.map(text -> text + " Nothing was changed.")
                    .orElse("Done. All sessions of the account have ended. Log in again."));
            return problem.isEmpty();
        } catch (EmailNotSentException error) {
            log.error("The code was not sent", LoggableException.of(error));
            terminal.say("The email could not be sent. Nothing was changed.");
        } catch (RuntimeException error) {
            // Not passed on: Spring would log it with its messages.
            log.error("The command failed", LoggableException.of(error));
            terminal.say("The command failed. Run it again: it says whether an admin exists now.");
        }
        return false;
    }

    /** Returns why it stopped, or nothing when the role was granted. */
    private Optional<String> tryToGrant(Terminal terminal, InstantSource clock) {
        if (!emails.isConfigured()) {
            return Optional.of("Email is not configured.");
        }
        if (security.adminExists()) {
            return Optional.of("There is an admin already.");
        }

        int mistakes = 0;
        UserAccount account;
        while (true) {
            var email = terminal.ask("Email");
            var password = email == null ? null : terminal.askHidden("Password");
            if (password == null) {
                return Optional.of("Cancelled.");
            }
            var proven = activeAccount(email, password);
            if (proven.isPresent()) {
                account = proven.get();
                break;
            }
            // The same for all three, as at the login.
            terminal.say("Unknown address, wrong password or locked account.");
            if (++mistakes == MISTAKES) {
                return Optional.of("Too many wrong attempts.");
            }
        }

        // Enough for the few guesses that are left. Exists only here and in the email.
        var code = "%08d".formatted(new SecureRandom().nextInt(100_000_000));
        emails.sendAdminCode(account.getEmail(), code);
        var end = clock.instant().plus(CODE_VALIDITY);
        terminal.say("A code was sent to this address. It is valid for 10 minutes.");
        while (true) {
            var typed = terminal.askHidden("Code");
            if (typed == null) {
                return Optional.of("Cancelled.");
            }
            if (!clock.instant().isBefore(end)) {
                return Optional.of("The code has expired.");
            }
            if (MessageDigest.isEqual(
                    typed.strip().getBytes(StandardCharsets.UTF_8), code.getBytes(StandardCharsets.UTF_8))) {
                break;
            }
            terminal.say("Wrong code.");
            if (++mistakes == MISTAKES) {
                return Optional.of("Too many wrong attempts.");
            }
        }

        terminal.say("Account:     " + account.getId());
        terminal.say("Registered:  " + account.getCreatedAt());
        terminal.say("Environment: " + describeEnvironment());
        if (!CONFIRMATION.equals(terminal.ask("Type " + CONFIRMATION + " to make this account the first admin"))) {
            return Optional.of("Not confirmed.");
        }
        return switch (changes.grantFirstAdmin(account.getId(), account.getSecurityVersion())) {
            case GRANTED -> Optional.empty();
            case ADMIN_EXISTS -> Optional.of("There is an admin already.");
            case ACCOUNT_CHANGED -> Optional.of("The account has changed meanwhile.");
        };
    }

    /** Hash, status and version come from one query, so they belong together. */
    private Optional<UserAccount> activeAccount(String email, String password) {
        var account = accounts.findByEmail(EmailAddress.normalize(email));
        var correct = passwords.matches(
                PasswordPolicy.normalize(password),
                account.map(UserAccount::getPasswordHash).orElse(null));
        return account.filter(it -> correct && it.getStatus() == AccountStatus.ACTIVE);
    }

    /** Enough to notice the wrong server. Without the parameters, which could contain a password. */
    private String describeEnvironment() {
        var profiles = String.join(", ", environment.getActiveProfiles());
        return environment.getRequiredProperty("spring.datasource.url").replaceFirst("\\?.*", "")
                + (profiles.isEmpty() ? "" : ", profiles " + profiles);
    }
}
