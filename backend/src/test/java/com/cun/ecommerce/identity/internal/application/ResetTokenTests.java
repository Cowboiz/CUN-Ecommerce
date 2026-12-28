package com.cun.ecommerce.identity.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.MessageDigest;
import java.util.Base64;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ResetTokenTests {

    @Test
    void tokenHas32RandomBytesThatFitIntoALink() {
        var tokens = Stream.generate(ResetToken::random)
                .limit(1000)
                .map(ResetToken::value)
                .collect(Collectors.toSet());

        assertThat(tokens).hasSize(1000).allSatisfy(token -> {
            assertThat(token).matches("[A-Za-z0-9_-]{43}");
            assertThat(Base64.getUrlDecoder().decode(token)).hasSize(32);
        });
    }

    @Test
    void onlyTheHashIsForTheDatabase() throws Exception {
        var token = ResetToken.random();

        assertThat(token.hash())
                .isEqualTo(MessageDigest.getInstance("SHA-256")
                        .digest(token.value().getBytes()));
        assertThat(ResetToken.of(token.value()).orElseThrow().hash()).isEqualTo(token.hash());
        assertThat(token.toString()).doesNotContain(token.value());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                " ",
                "short",
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA\n",
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA+"
            })
    void anotherFormIsNoToken(String text) {
        assertThat(ResetToken.of(text)).isEmpty();
    }
}
