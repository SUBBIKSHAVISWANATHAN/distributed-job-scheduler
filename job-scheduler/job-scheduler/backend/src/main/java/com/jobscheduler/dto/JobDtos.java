package com.jobscheduler.dto;

import com.jobscheduler.enums.JobStatus;
import com.jobscheduler.enums.JobType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public class JobDtos {

    public record JobRequest(
            @NotBlank String name,
            @NotNull JobType type,
            String payload,
            Instant runAt,           // required for DELAYED / SCHEDULED, ignored for IMMEDIATE
            Integer maxAttempts,
            String cronExpression    // required for CRON type (e.g. "*/5 * * * * *")
    ) {}

    /** Create multiple jobs in one API call. All share the same batch ID. */
    public record BatchJobRequest(
            @NotBlank String batchName,
            @NotNull @Size(min = 1, max = 100) List<JobRequest> jobs
    ) {}

    public record BatchJobResponse(
            String batchId,
            int totalJobs,
            List<JobResponse> jobs
    ) {}

    public record JobResponse(
            Long id,
            String name,
            JobType type,
            String payload,
            JobStatus status,
            Instant runAt,
            Integer attemptCount,
            Integer maxAttempts,
            String claimedBy,
            Instant claimedAt,
            String lastFailureReason,
            Long queueId,
            String cronExpression,
            String batchId,
            Long cronParentId,
            Instant createdAt,
            Instant updatedAt
    ) {}
}
