package com.jobscheduler.enums;

public enum RetryStrategy {
    FIXED_DELAY,
    LINEAR_BACKOFF,
    EXPONENTIAL_BACKOFF
}
