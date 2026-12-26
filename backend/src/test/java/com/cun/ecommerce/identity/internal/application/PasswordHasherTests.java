package com.cun.ecommerce.identity.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.crypto.password.PasswordEncoder;

class PasswordHasherTests {

    private static final String PASSWORD = "violet-kettle-on-a-boat";
    private static final Duration LONG = Duration.ofSeconds(30);

    private final PasswordHasher bcrypt = new PasswordHasher(new IdentityProperties(
            new IdentityProperties.Limit(10, Duration.ofHours(1)), new IdentityProperties.PasswordHashing(null, LONG)));

    @Test
    void hashNamesItsAlgorithmAndCostAndHasItsOwnSalt() {
        var first = bcrypt.hash(PASSWORD);
        var second = bcrypt.hash(PASSWORD);

        assertThat(first).startsWith("{bcrypt}$2a$12$").hasSize("{bcrypt}".length() + 60);
        assertThat(second).startsWith("{bcrypt}$2a$12$").isNotEqualTo(first);
        assertThat(bcrypt.matches(PASSWORD, first)).isTrue();
        assertThat(bcrypt.matches(PASSWORD, second)).isTrue();
        assertThat(bcrypt.matches(PASSWORD + " ", first)).isFalse();
        assertThat(bcrypt.matches("Violet-kettle-on-a-boat", first)).isFalse();
    }

    /** The last of 72 bytes still counts, which is the reason for the limit. */
    @Test
    void theLastAcceptedByteCounts() {
        var start = "violet-kettle-on-a-boat-with-nine-quiet-geese-and-one-loud-duck-at-dusk";
        var hash = bcrypt.hash(start + "!");

        assertThat(bcrypt.matches(start + "!", hash)).isTrue();
        assertThat(bcrypt.matches(start + "?", hash)).isFalse();
        assertThatThrownBy(() -> bcrypt.hash(start + "!!")).isInstanceOf(IllegalArgumentException.class);
    }

    /** Also no plain text: a stored password without a hash never matches. */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(
            strings = {
                PASSWORD,
                "{noop}" + PASSWORD,
                "{unknown}" + PASSWORD,
                "{bcrypt}",
                "{bcrypt}" + PASSWORD,
                "{bcrypt}$2a$12$tooshort",
                "{bcrypt",
                "{}x"
            })
    void damagedOrUnknownHashIsAWrongPassword(String stored) {
        assertThat(bcrypt.matches(PASSWORD, stored)).isFalse();
    }

    @Test
    void byDefaultAsManyCalculationsAsProcessors() {
        assertThat(new IdentityProperties.PasswordHashing(null, LONG).parallel())
                .isEqualTo(Runtime.getRuntime().availableProcessors());
    }

    @Test
    void oneMoreCalculationThanAllowedIsRefused() throws Exception {
        var encoder = new HeldEncoder(2);
        var hasher = new PasswordHasher(encoder, 2, Duration.ZERO);
        var first = CompletableFuture.supplyAsync(() -> hasher.hash(PASSWORD));
        var second = CompletableFuture.supplyAsync(() -> hasher.matches(PASSWORD, "x"));
        encoder.awaitAllRunning();

        assertThatThrownBy(() -> hasher.hash(PASSWORD))
                .isInstanceOfSatisfying(
                        RateLimitedException.class,
                        error -> assertThat(error.retryAfter()).isEqualTo(Duration.ofSeconds(5)));

        encoder.finish.countDown();
        assertThat(first.get(10, TimeUnit.SECONDS)).isEqualTo("hash");
        assertThat(second.get(10, TimeUnit.SECONDS)).isTrue();
        // Both permits are back.
        assertThat(hasher.hash(PASSWORD)).isEqualTo("hash");
    }

    @Test
    void waitingCalculationRunsAsSoonAsOneEnds() throws Exception {
        var encoder = new HeldEncoder(1);
        var hasher = new PasswordHasher(encoder, 1, LONG);
        var first = CompletableFuture.supplyAsync(() -> hasher.hash(PASSWORD));
        encoder.awaitAllRunning();
        var second = CompletableFuture.supplyAsync(() -> hasher.hash(PASSWORD));

        assertThat(second).isNotDone();
        encoder.finish.countDown();

        assertThat(first.get(10, TimeUnit.SECONDS)).isEqualTo("hash");
        assertThat(second.get(10, TimeUnit.SECONDS)).isEqualTo("hash");
    }

    @Test
    void failedCalculationGivesItsPermitBack() {
        var hasher = new PasswordHasher(new FailingEncoder(), 1, Duration.ZERO);

        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> hasher.hash(PASSWORD)).isInstanceOf(UnsupportedOperationException.class);
            assertThatThrownBy(() -> hasher.matches(PASSWORD, "x")).isInstanceOf(UnsupportedOperationException.class);
        }
    }

    @Test
    void interruptedWaitIsNoSuccessAndTakesNoPermit() {
        var hasher = new PasswordHasher(new HeldEncoder(0), 1, LONG);
        Thread.currentThread().interrupt();

        assertThatThrownBy(() -> hasher.hash(PASSWORD)).isInstanceOf(IllegalStateException.class);
        assertThat(Thread.interrupted()).isTrue();
    }

    /** Every calculation waits for a signal, so the test decides what runs at the same time. */
    private static class HeldEncoder implements PasswordEncoder {

        final CountDownLatch running;
        final CountDownLatch finish = new CountDownLatch(1);

        HeldEncoder(int expected) {
            running = new CountDownLatch(expected);
        }

        void awaitAllRunning() throws InterruptedException {
            assertThat(running.await(10, TimeUnit.SECONDS)).isTrue();
        }

        private void hold() {
            running.countDown();
            try {
                assertThat(finish.await(10, TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException error) {
                throw new IllegalStateException(error);
            }
        }

        @Override
        public String encode(CharSequence password) {
            hold();
            return "hash";
        }

        @Override
        public boolean matches(CharSequence password, String storedHash) {
            hold();
            return true;
        }
    }

    private static class FailingEncoder implements PasswordEncoder {

        @Override
        public String encode(CharSequence password) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean matches(CharSequence password, String storedHash) {
            throw new UnsupportedOperationException();
        }
    }
}
