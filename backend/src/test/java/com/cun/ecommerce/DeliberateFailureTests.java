package com.cun.ecommerce;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DeliberateFailureTests {

    @Test
    void failsOnPurpose() {
        assertThat( 1+1 ).isEqualTo( 2 );
    }
}
