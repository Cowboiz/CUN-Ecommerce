package com.cun.ecommerce.identity.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cun.ecommerce.identity.internal.domain.AccountStatus;
import com.cun.ecommerce.identity.internal.domain.UserAccount;
import com.cun.ecommerce.identity.internal.persistence.PasswordResetTokens;
import com.cun.ecommerce.identity.internal.persistence.UserAccountRepository;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

/**
 * What happens to started and waiting work when the application stops. Spring closes the worker first and then what it
 * uses, here a stand-in for the database.
 */
@Timeout(30)
@ExtendWith(OutputCaptureExtension.class)
class ResetLinkWorkerShutdownTests {

    private static final String EMAIL = "canary-an@example.test";

    private final UserAccountRepository accounts = mock();
    private final PasswordResetLimit limit = mock();
    private final AccountChanges changes = mock();
    private final EmailSender emails = mock();

    private final AtomicBoolean databaseClosed = new AtomicBoolean();
    private final AtomicInteger lookups = new AtomicInteger();
    private final AtomicInteger lookupsAfterClosing = new AtomicInteger();
    private final AtomicInteger sent = new AtomicInteger();
    private final List<Thread> threads = new CopyOnWriteArrayList<>();
    private final CountDownLatch bothAreSending = new CountDownLatch(ResetLinkWorker.THREADS);
    /** The slow mail server. Like a real read from the network, it does not notice an interrupt. */
    private final CountDownLatch mailServerAnswers = new CountDownLatch(1);

    private AnnotationConfigApplicationContext application;
    private ResetLinkWorker worker;

    @BeforeEach
    void start() {
        var account = mock(UserAccount.class);
        when(account.getId()).thenReturn(UUID.randomUUID());
        when(account.getEmail()).thenReturn(EMAIL);
        when(account.getStatus()).thenReturn(AccountStatus.ACTIVE);
        when(emails.isConfigured()).thenReturn(true);
        when(limit.countAccount(anyString())).thenReturn(true);
        when(changes.createResetLink(any(), any())).thenReturn(true);
        when(accounts.findByEmail(anyString())).thenAnswer(call -> {
            lookups.incrementAndGet();
            if (databaseClosed.get()) {
                lookupsAfterClosing.incrementAndGet();
            }
            return Optional.of(account);
        });
        doAnswer(call -> {
                    threads.add(Thread.currentThread());
                    bothAreSending.countDown();
                    awaitUninterruptibly(mailServerAnswers);
                    sent.incrementAndGet();
                    return null;
                })
                .when(emails)
                .sendResetLink(any(), any());

        application = new AnnotationConfigApplicationContext();
        AutoCloseable database = () -> databaseClosed.set(true);
        application.registerBean("database", AutoCloseable.class, () -> database);
        application.registerBean(
                "accounts", UserAccountRepository.class, () -> accounts, bean -> bean.setDependsOn("database"));
        application.registerBean(PasswordResetLimit.class, () -> limit);
        application.registerBean(AccountChanges.class, () -> changes);
        application.registerBean(PasswordResetTokens.class, () -> mock());
        application.registerBean(EmailSender.class, () -> emails);
        application.registerBean(ResetLinkWorker.class);
        application.refresh();
        worker = application.getBean(ResetLinkWorker.class);
    }

    @AfterEach
    void release() {
        mailServerAnswers.countDown();
        application.close();
    }

    /** The mail server answers only after the application has closed everything. */
    @Test
    void waitingRequestsAreDroppedAlsoWhenTheMailServerIsSlow(CapturedOutput output) throws Exception {
        fill(ResetLinkWorker.WAITING);

        var begin = System.nanoTime();
        application.close();
        var duration = Duration.ofNanos(System.nanoTime() - begin);

        assertThat(databaseClosed).isTrue();
        assertThat(sent).as("still sending").hasValue(0);
        mailServerAnswers.countDown();
        awaitEndOfThreads();
        assertThat(lookupsAfterClosing).as("work after the database has closed").hasValue(0);
        assertThat(lookups).hasValue(ResetLinkWorker.THREADS);
        assertThat(sent).hasValue(ResetLinkWorker.THREADS);
        // Less than the time that Docker leaves after the last request (app.yaml).
        assertThat(duration).isLessThan(Duration.ofSeconds(8));
        assertThat(output)
                .containsOnlyOnce("100 reset links not sent: the application is stopping")
                .doesNotContain("canary");
    }

    /** The mail server answers while the application is stopping. */
    @Test
    void startedEmailsFinishBeforeTheDatabaseCloses() throws Exception {
        fill(3);

        var closing = CompletableFuture.runAsync(application::close);
        awaitRefusal();
        assertThat(databaseClosed).as("waits for the emails").isFalse();
        mailServerAnswers.countDown();
        closing.get(10, TimeUnit.SECONDS);

        awaitEndOfThreads();
        assertThat(sent).hasValue(ResetLinkWorker.THREADS);
        assertThat(lookups).hasValue(ResetLinkWorker.THREADS);
    }

    @Test
    void idleWorkerStopsAtOnce(CapturedOutput output) {
        var begin = System.nanoTime();
        application.close();

        assertThat(Duration.ofNanos(System.nanoTime() - begin)).isLessThan(Duration.ofSeconds(2));
        worker.submit(EMAIL);
        assertThat(lookups).hasValue(0);
        assertThat(output)
                .containsOnlyOnce("Reset link not sent: the application is stopping")
                .doesNotContain("canary", "reset links not sent", "Timed out");
    }

    private void fill(int waiting) throws InterruptedException {
        for (int i = 0; i < ResetLinkWorker.THREADS; i++) {
            worker.submit(EMAIL);
        }
        assertThat(bothAreSending.await(10, TimeUnit.SECONDS)).isTrue();
        for (int i = 0; i < waiting; i++) {
            worker.submit(EMAIL);
        }
    }

    /** Until the worker refuses new work, so its shutdown has begun. A request accepted before that is only one more in the line. */
    private void awaitRefusal() throws InterruptedException {
        while (!worker.isStopping()) {
            Thread.sleep(5);
        }
    }

    private void awaitEndOfThreads() throws InterruptedException {
        for (var thread : threads) {
            assertThat(thread.join(Duration.ofSeconds(10)))
                    .as("thread has ended")
                    .isTrue();
        }
    }

    private static void awaitUninterruptibly(CountDownLatch latch) {
        boolean interrupted = false;
        while (true) {
            try {
                latch.await();
                break;
            } catch (InterruptedException ignored) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
