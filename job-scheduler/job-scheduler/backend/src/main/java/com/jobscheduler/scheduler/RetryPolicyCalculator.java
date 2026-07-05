package com.jobscheduler.scheduler;

import com.jobscheduler.enums.RetryStrategy;
import org.springframework.stereotype.Component;

/**
 * Pure, side-effect-free retry delay calculator. Kept separate from the scheduler service so it can
 * be unit tested in isolation without touching the database or the scheduling framework.
 */
@Component
public class RetryPolicyCalculator {

    /**
     * Computes the delay (in milliseconds) to wait before the next retry attempt.
     *
     * @param strategy      the configured retry strategy for the queue
     * @param baseDelayMs   the base delay configured on the queue
     * @param attemptNumber the attempt number that just failed (1-indexed: 1 = first attempt failed)
     */
    public long computeDelayMs(RetryStrategy strategy, long baseDelayMs, int attemptNumber) {
        if (baseDelayMs < 0) {
            throw new IllegalArgumentException("baseDelayMs must not be negative");
        }
        if (attemptNumber < 1) {
            throw new IllegalArgumentException("attemptNumber must be >= 1");
        }

        return switch (strategy) {
            case FIXED_DELAY -> baseDelayMs;
            case LINEAR_BACKOFF -> baseDelayMs * attemptNumber;
            case EXPONENTIAL_BACKOFF -> baseDelayMs * (long) Math.pow(2, attemptNumber - 1);
        };
    }
}
