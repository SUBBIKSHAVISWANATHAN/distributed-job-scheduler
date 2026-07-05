package com.jobscheduler.dto;

import com.jobscheduler.enums.RetryStrategy;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

public class QueueDtos {

    public record QueueRequest(
            @NotBlank String name,
            @NotNull Integer priority,
            @NotNull @Min(1) Integer concurrencyLimit,
            @NotNull @Min(0) Integer retryCount,
            RetryStrategy retryStrategy,
            @Min(0) Long retryDelayMs
    ) {}

    public record QueueResponse(
            Long id,
            String name,
            Integer priority,
            Integer concurrencyLimit,
            Integer retryCount,
            RetryStrategy retryStrategy,
            Long retryDelayMs,
            Boolean paused,
            Long projectId,
            Instant createdAt,
            Instant updatedAt,
            long jobCount
    ) {}
}
