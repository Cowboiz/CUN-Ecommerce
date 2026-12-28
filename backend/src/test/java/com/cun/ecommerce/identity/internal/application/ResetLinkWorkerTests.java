package com.cun.ecommerce.identity.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cun.ecommerce.identity.internal.persistence.PasswordResetTokens;
import com.cun.ecommerce.identity.internal.persistence.UserAccountRepository;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.Timeout.ThreadMode;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** The two threads and the line in front of them (ID-14), without a database. */
@ExtendWith(OutputCaptureExtension.class)
class ResetLinkWorkerTests {

    private static final String EMAIL = "canary-an@example.test";

    private final UserAccountRepository accounts = mock();
    private final PasswordResetLimit limit = mock();
    private final EmailSender emails = mock();
    private final AtomicInteger done = new AtomicInteger();
    private final Set<String> threads = ConcurrentHashMap.newKeySet();
    private ResetLinkWorker worker;

    @BeforeEach
    void create() {
        worker = new ResetLinkWorker(
                accounts, limit, mock(AccountChanges.class), mock(PasswordResetTokens.class), emails);
    }

    /** In a thread of its own, because a mistake here blocks the thread of the request for good. */
    @Test
    @Timeout(value = 20, threadMode = ThreadMode.SEPARATE_THREAD)
    void fullLineLosesTheRequestInsteadOfSlowingItsThread(CapturedOutput output) throws Exception {
        var open = new CountDownLatch(1);
        when(emails.isConfigured()).thenReturn(true);
        when(accounts.findByEmail(anyString())).thenAnswer(call -> {
            threads.add(Thread.currentThread().getName());
            open.await();
            done.incrementAndGet();
            return Optional.empty();
        });
        int fits = ResetLinkWorker.THREADS + ResetLinkWorker.WAITING;
        var start = System.nanoTime();

        for (int i = 0; i < fits; i++) {
            worker.submit(EMAIL);
            // The first two must have left the line before it is filled.
            while (i < ResetLinkWorker.THREADS && threads.size() <= i) {
                Thread.sleep(5);
            }
        }
        assertThat(output).doesNotContain("too many are waiting");
        worker.submit(EMAIL);

        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(5));
        assertThat(output)
                .containsOnlyOnce("Reset link not sent: too many are waiting")
                .doesNotContain("canary");
        open.countDown();
        await(() -> done.get() == fits);
        worker.stop();
        assertThat(done).hasValue(102).hasValue(fits);
        assertThat(threads).hasSize(2).allMatch(name -> name.startsWith("reset-link-"));
    }

    @Test
    void unexpectedErrorIsLoggedWithoutItsMessageAndTheWorkerContinues(CapturedOutput output) {
        when(emails.isConfigured()).thenReturn(true);
        when(accounts.findByEmail(any()))
                .thenThrow(new IllegalStateException("cannot read " + EMAIL))
                .thenReturn(Optional.empty());

        worker.submit(EMAIL);
        worker.submit(EMAIL);
        await(() -> output.getOut().contains("Reset link not sent: unknown address")
                && output.getOut().contains("IllegalStateException"));
        worker.stop();

        assertThat(output)
                .contains(
                        "Reset link not sent",
                        "java.lang.IllegalStateException",
                        "Reset link not sent: unknown address")
                .doesNotContain("canary");
    }

    @Test
    void withoutEmailSettingsNoLinkIsCreated(CapturedOutput output) {
        worker.submit(EMAIL);
        await(() -> output.getOut().contains("Reset link not sent"));
        worker.stop();

        assertThat(output)
                .contains("Reset link not sent: email is not configured")
                .doesNotContain("canary");
        verifyNoInteractions(accounts, limit);
    }

    private static void await(BooleanSupplier condition) {
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            while (!condition.getAsBoolean()) {
                Thread.sleep(5);
            }
        });
    }
}
