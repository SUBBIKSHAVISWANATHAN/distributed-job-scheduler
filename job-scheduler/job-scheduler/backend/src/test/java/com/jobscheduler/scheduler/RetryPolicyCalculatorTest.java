package com.jobscheduler.scheduler;

import com.jobscheduler.enums.RetryStrategy;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RetryPolicyCalculatorTest {

    private final RetryPolicyCalculator calculator = new RetryPolicyCalculator();

    @Test
    void fixedDelay_alwaysReturnsBaseDelay() {
        assertThat(calculator.computeDelayMs(RetryStrategy.FIXED_DELAY, 1000, 1)).isEqualTo(1000);
        assertThat(calculator.computeDelayMs(RetryStrategy.FIXED_DELAY, 1000, 5)).isEqualTo(1000);
    }

    @Test
    void linearBackoff_scalesWithAttemptNumber() {
        assertThat(calculator.computeDelayMs(RetryStrategy.LINEAR_BACKOFF, 1000, 1)).isEqualTo(1000);
        assertThat(calculator.computeDelayMs(RetryStrategy.LINEAR_BACKOFF, 1000, 3)).isEqualTo(3000);
    }

    @Test
    void exponentialBackoff_doublesEachAttempt() {
        assertThat(calculator.computeDelayMs(RetryStrategy.EXPONENTIAL_BACKOFF, 1000, 1)).isEqualTo(1000);
        assertThat(calculator.computeDelayMs(RetryStrategy.EXPONENTIAL_BACKOFF, 1000, 2)).isEqualTo(2000);
        assertThat(calculator.computeDelayMs(RetryStrategy.EXPONENTIAL_BACKOFF, 1000, 4)).isEqualTo(8000);
    }

    @Test
    void rejectsNegativeBaseDelay() {
        assertThatThrownBy(() -> calculator.computeDelayMs(RetryStrategy.FIXED_DELAY, -1, 1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsInvalidAttemptNumber() {
        assertThatThrownBy(() -> calculator.computeDelayMs(RetryStrategy.FIXED_DELAY, 1000, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
