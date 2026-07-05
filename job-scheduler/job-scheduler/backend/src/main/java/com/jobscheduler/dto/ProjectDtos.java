package com.jobscheduler.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public class ProjectDtos {

    public record ProjectRequest(
            @NotBlank @Size(max = 150) String name,
            @Size(max = 1000) String description
    ) {}

    public record ProjectResponse(
            Long id,
            String name,
            String description,
            Instant createdAt,
            Instant updatedAt,
            long queueCount
    ) {}
}
