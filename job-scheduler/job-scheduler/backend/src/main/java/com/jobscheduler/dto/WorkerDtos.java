package com.jobscheduler.dto;

import com.jobscheduler.enums.WorkerStatus;

import java.time.Instant;

public class WorkerDtos {

    public record WorkerResponse(
            Long id,
            String name,
            WorkerStatus status,
            Instant lastSeen,
            Instant createdAt
    ) {}
}
