package com.cun.ecommerce.identity.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.Timeout.ThreadMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.crypto.bcrypt.BCrypt;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class PasswordHasherTests {

    private static final String PASSWORD = "violet-kettle-on-a-boat";
    private static final Duration LONG = Duration.ofSeconds(30);

    private final PasswordHasher bcrypt = new PasswordHasher(
            RegistrationLimitTests.settings(new IdentityProperties.PasswordHashing(null, LONG), Duration.ofHours(12)));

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
        // Bcrypt itself ignores the rest when it compares.
        assertThat(new BCryptPasswordEncoder().matches(start + "!!", hash.substring("{bcrypt}".length())))
                .isTrue();
        assertThat(bcrypt.matches(start + "!!", hash)).isFalse();
        assertThat(bcrypt.matches(start + "!" + "x".repeat(10_000), hash)).isFalse();
    }

    /** Java would hash "?" instead of half a character. */
    @Test
    void halfACharacterMatchesNothing() {
        var hash = "{bcrypt}" + new BCryptPasswordEncoder(4).encode("violet-kettle-?");

        assertThat(bcrypt.matches("violet-kettle-?", hash)).isTrue();
        assertThat(bcrypt.matches("violet-kettle-\uD83D", hash)).isFalse();
    }

    static Stream<Arguments> passwordsForTheEncoder() {
        var longest = "x".repeat(72);
        var hash = "{bcrypt}" + new BCryptPasswordEncoder(4).encode(PASSWORD);
        var madeUp = PasswordHasher.MADE_UP_HASH;
        var other = PasswordHasher.MADE_UP_PASSWORD;
        return Stream.of(
                Arguments.of("usual", PASSWORD, hash, PASSWORD, hash),
                Arguments.of("empty", "", hash, "", hash),
                Arguments.of("72 bytes", longest, hash, longest, hash),
                Arguments.of("72 bytes in 18 characters", "😀".repeat(18), hash, "😀".repeat(18), hash),
                Arguments.of("73 bytes", longest + "x", hash, other, hash),
                Arguments.of("73 bytes in 37 characters", "é".repeat(36) + "x", hash, other, hash),
                Arguments.of("very long", "x".repeat(100_000), hash, other, hash),
                Arguments.of("first half of a character", "violet-\uD83D", hash, other, hash),
                Arguments.of("second half of a character", "\uDE00-violet", hash, other, hash),
                Arguments.of("halves in the wrong order", "\uDE00\uD83D", hash, other, hash),
                Arguments.of("no account", PASSWORD, null, PASSWORD, madeUp),
                Arguments.of("damaged hash", PASSWORD, hash + "x", PASSWORD, madeUp),
                Arguments.of("73 bytes, no account", longest + "x", null, other, madeUp),
                Arguments.of("half a character, damaged hash", "\uD83D", hash + "x", other, madeUp));
    }

    /**
     * What bcrypt really gets: never a password that it would cut or change, but always one calculation. The encoder says yes
     * to everything, so only the class itself can refuse.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource
    void passwordsForTheEncoder(String name, String password, String stored, String usedPassword, String usedHash) {
        var encoder = mock(PasswordEncoder.class);
        when(encoder.matches(any(), any())).thenReturn(true);

        var result = new PasswordHasher(encoder, 1, Duration.ZERO).matches(password, stored);

        // Not with verify: a failure would print the password.
        var calls = mockingDetails(encoder).getInvocations();
        assertThat(calls).hasSize(1);
        var arguments = calls.iterator().next().getArguments();
        assertThat(usedPassword.contentEquals((CharSequence) arguments[0]))
                .as("expected password for the encoder")
                .isTrue();
        assertThat(arguments[1]).isEqualTo(usedHash);
        assertThat(result).isEqualTo(password.equals(usedPassword) && usedHash.equals(stored));
    }

    @Test
    void madeUpPasswordIsPossible() {
        assertThat(PasswordPolicy.whyImpossible(PasswordHasher.MADE_UP_PASSWORD))
                .isEmpty();
    }

    /** A new password is checked before. If somebody forgets it, nothing is stored that another password would match. */
    @ParameterizedTest
    @ValueSource(strings = {"\uD83D", "xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx"})
    void impossiblePasswordIsNotHashed(String password) {
        var encoder = mock(PasswordEncoder.class);
        var hasher = new PasswordHasher(encoder, 1, Duration.ZERO);

        assertThatThrownBy(() -> hasher.hash(password))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining(password);

        verifyNoInteractions(encoder);
    }

    static Stream<Arguments> comparisons() {
        var hash = "{bcrypt}" + new BCryptPasswordEncoder(4).encode(PASSWORD);
        var madeUp = PasswordHasher.MADE_UP_HASH;
        return Stream.of(
                Arguments.of("correct", PASSWORD, hash, hash, true),
                Arguments.of("wrong", "x", hash, hash, false),
                Arguments.of("no account", PASSWORD, null, madeUp, false),
                Arguments.of("damaged", PASSWORD, hash + "x", madeUp, false),
                Arguments.of("dangerous cost", PASSWORD, hash.replace("$04$", "$31$"), madeUp, false),
                Arguments.of("unknown algorithm", PASSWORD, "{unknown}x", madeUp, false),
                Arguments.of("too long", "x".repeat(73), hash, hash, false),
                Arguments.of("too long, no account", "x".repeat(73), null, madeUp, false));
    }

    /** ID-04: whatever is wrong, the work is the same. A login adds nothing to it. */
    @ParameterizedTest(name = "{0}")
    @MethodSource
    void comparisons(String name, String password, String stored, String compared, boolean result) {
        var calculations = new ArrayList<String>();
        var encoder = new PasswordEncoder() {
            @Override
            public String encode(CharSequence raw) {
                throw new UnsupportedOperationException();
            }

            @Override
            public boolean matches(CharSequence raw, String hash) {
                calculations.add(hash);
                // As if everything matched, except what is wrong by itself.
                return !name.equals("wrong");
            }
        };

        assertThat(new PasswordHasher(encoder, 1, Duration.ZERO).matches(password, stored))
                .isEqualTo(result);

        assertThat(calculations).containsExactly(compared);
    }

    /** Otherwise the comparison with it would end at once, without the work. */
    @Test
    void madeUpHashIsRealWorkWithTheUsualCost() {
        assertThat(PasswordHasher.isReadable(PasswordHasher.MADE_UP_HASH)).isTrue();
        assertThat(PasswordHasher.MADE_UP_HASH)
                .startsWith(bcrypt.hash(PASSWORD).substring(0, "{bcrypt}$2a$12$".length()));
        var salt = PasswordHasher.MADE_UP_HASH.substring("{bcrypt}".length(), "{bcrypt}$2a$12$".length() + 22);
        assertThat(BCrypt.hashpw(PASSWORD, salt)).startsWith(salt).hasSize(60);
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

    /**
     * Each differs from a correct hash of this password in one place. Cost 4, the fastest. A wrong cost must be refused before
     * the calculation: 31 would keep a processor busy for more than a day, so a mistake here ends at the time limit.
     */
    @ParameterizedTest
    @CsvSource({
        "'$2a$04$', '$2a$03$'",
        "'$2a$04$', '$2a$00$'",
        "'$2a$04$', '$2a$15$'",
        "'$2a$04$', '$2a$31$'",
        "'$2a$04$', '$2a$32$'",
        "'$2a$04$', '$2a$99$'",
        "'$2a$04$', '$2a$4$'",
        "'$2a$04$', '$2a$004$'",
        "'$2a$04$', '$2a$-4$'",
        "'$2a$04$', '$2a$aa$'",
        "'$2a$04$', '$2a$$'",
        "'$2a$04$', '$2$04$'",
        "'$2a$04$', '$2c$04$'",
        "'$2a$04$', '$2x$04$'",
        "'$2a$04$', '$3a$04$'",
        "'$2a$04$', '2a$04$'",
        "'$2a$04$', ' $2a$04$'",
        "'$2a$04$', '{bcrypt}$2a$04$'"
    })
    @Timeout(value = 20, threadMode = ThreadMode.SEPARATE_THREAD)
    void wrongParametersAreAWrongPassword(String right, String wrong) {
        var hash = "{bcrypt}" + new BCryptPasswordEncoder(4).encode(PASSWORD);
        assertThat(bcrypt.matches(PASSWORD, hash)).isTrue();

        assertThat(bcrypt.matches(PASSWORD, hash.replace(right, wrong))).isFalse();
    }

    @Test
    void damagedSaltOrChecksumIsAWrongPassword() {
        var hash = "{bcrypt}" + new BCryptPasswordEncoder(4).encode(PASSWORD);
        int salt = "{bcrypt}$2a$04$".length();
        int checksum = salt + 22;

        for (int place : new int[] {salt, checksum - 1, checksum, hash.length() - 1}) {
            for (var character : List.of("!", " ", "$", "\n", "\u0000", "é", "😀", "")) {
                var damaged = hash.substring(0, place) + character + hash.substring(place + 1);
                assertThat(bcrypt.matches(PASSWORD, damaged)).as(damaged).isFalse();
            }
        }
        for (var damaged : List.of(
                hash.substring(0, checksum),
                hash.substring(0, salt),
                hash + "x",
                hash + "\n",
                hash + hash.substring(salt))) {
            assertThat(bcrypt.matches(PASSWORD, damaged)).as(damaged).isFalse();
        }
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
        var second = CompletableFuture.supplyAsync(
                () -> hasher.matches(PASSWORD, PasswordHasher.MADE_UP_HASH.replace("$12$", "$04$")));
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
