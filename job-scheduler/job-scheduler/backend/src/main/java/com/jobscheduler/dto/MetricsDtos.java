package com.jobscheduler.dto;

import java.util.Map;

public class MetricsDtos {

    public record MetricsResponse(
            long totalJobs,
            long queuedJobs,
            long scheduledJobs,
            long runningJobs,
            long completedJobs,
            long retryScheduledJobs,
            long deadLetterJobs,
            long activeWorkers,
            Map<String, Long> jobsByStatus
    ) {}
}
