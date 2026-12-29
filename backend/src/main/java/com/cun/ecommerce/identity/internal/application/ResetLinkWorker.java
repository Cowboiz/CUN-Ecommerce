package com.cun.ecommerce.identity.internal.application;

import com.cun.ecommerce.common.LoggableException;
import com.cun.ecommerce.identity.internal.domain.AccountStatus;
import com.cun.ecommerce.identity.internal.persistence.PasswordResetTokens;
import com.cun.ecommerce.identity.internal.persistence.UserAccountRepository;
import jakarta.annotation.PreDestroy;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

/**
 * Creates and sends reset links behind the request. Only here is the account looked up, so neither the answer nor its time can
 * show whether it exists. Whatever goes wrong is only in the log; the user asks again. No link is kept for a second try.
 */
@Component
class ResetLinkWorker {

    /** Few, because a slow mail server keeps each of them busy. */
    static final int THREADS = 2;

    static final int WAITING = 100;

    private static final Logger log = LoggerFactory.getLogger(ResetLinkWorker.class);

    private final UserAccountRepository accounts;
    private final PasswordResetLimit limit;
    private final AccountChanges changes;
    private final PasswordResetTokens tokens;
    private final EmailSender emails;
    /** Not a bean: Spring would then use it for other work too, and drop its own. */
    private final ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();

    ResetLinkWorker(
            UserAccountRepository accounts,
            PasswordResetLimit limit,
            AccountChanges changes,
            PasswordResetTokens tokens,
            EmailSender emails) {
        this.accounts = accounts;
        this.limit = limit;
        this.changes = changes;
        this.tokens = tokens;
        this.emails = emails;
        // A full line refuses by default. It must not run the work on the thread of the request, whose time would show
        // it.
        executor.setCorePoolSize(THREADS);
        executor.setMaxPoolSize(THREADS);
        executor.setQueueCapacity(WAITING);
        executor.setThreadNamePrefix("reset-link-");
        // See stop().
        executor.setAwaitTerminationSeconds(5);
        executor.initialize();
    }

    /** Returns at once, always without an error. */
    void submit(String normalizedEmail) {
        // Request ID and correlation ID, so that the lines of the worker can be found from the request.
        var ids = MDC.getCopyOfContextMap();
        try {
            executor.execute(() -> run(normalizedEmail, ids));
        } catch (TaskRejectedException refused) {
            log.error(
                    isStopping()
                            ? "Reset link not sent: the application is stopping"
                            : "Reset link not sent: too many are waiting");
        }
    }

    private void run(String normalizedEmail, Map<String, String> ids) {
        if (ids != null) {
            MDC.setContextMap(ids);
        }
        try {
            createAndSend(normalizedEmail);
        } catch (RuntimeException error) {
            log.error("Reset link not sent", LoggableException.of(error));
        } finally {
            MDC.clear();
        }
    }

    private void createAndSend(String normalizedEmail) {
        if (!emails.isConfigured()) {
            log.error("Reset link not sent: email is not configured");
            return;
        }
        var found = accounts.findByEmail(normalizedEmail);
        if (found.isEmpty()) {
            log.info("Reset link not sent: unknown address");
            return;
        }
        var account = found.get();
        if (account.getStatus() != AccountStatus.ACTIVE) {
            log(account.getId(), "Reset link not sent: the account is locked");
        } else if (!limit.countAccount(account.getEmail())) {
            log(account.getId(), "Reset link not sent: too many requests for this account");
        } else {
            var token = ResetToken.random();
            if (!changes.createResetLink(account.getId(), token.hash())) {
                log(account.getId(), "Reset link not sent: the account has changed meanwhile");
                return;
            }
            // Here the transaction has ended, so the link in the email already works.
            emails.sendResetLink(account.getEmail(), token);
            log(account.getId(), "Reset link sent");
        }
    }

    private static void log(UUID accountId, String message) {
        log.atInfo().addKeyValue("accountId", accountId).log(message);
    }

    @Scheduled(initialDelay = 10, fixedDelay = 60, timeUnit = TimeUnit.MINUTES)
    void deleteExpiredLinks() {
        try {
            tokens.deleteExpired();
        } catch (DataAccessException error) {
            log.warn("Expired reset links were not deleted", LoggableException.of(error));
        }
    }

    boolean isStopping() {
        return executor.getThreadPoolExecutor().isShutdown();
    }

    /**
     * Nothing from the line may start any more, because Spring closes the database next. The interrupt is only a request:
     * it does not guarantee that a running thread ends. Reading from the mail server ignores it, so a started email
     * normally still finishes. The 5 seconds limit how long the application waits, not how long the thread runs: it can
     * live on until the process ends. If it was not sending but still using the database, that work can fail.
     */
    @PreDestroy
    void stop() {
        int waiting = executor.getThreadPoolExecutor().shutdownNow().size();
        if (waiting > 0) {
            log.warn("{} reset links not sent: the application is stopping", waiting);
        }
        executor.shutdown();
    }
}
