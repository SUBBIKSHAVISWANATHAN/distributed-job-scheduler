package com.jobscheduler.enums;

public enum JobStatus {
    QUEUED,
    SCHEDULED,        // Delayed / cron jobs waiting for their run_at time
    CLAIMED,
    RUNNING,
    RETRY_SCHEDULED,  // Failed but will retry after delay
    COMPLETED,
    DEAD_LETTER       // Exhausted all retries, permanently failed
}
