package com.jobscheduler.service;

import com.jobscheduler.dto.MetricsDtos.MetricsResponse;
import com.jobscheduler.entity.User;
import com.jobscheduler.enums.JobStatus;
import com.jobscheduler.enums.WorkerStatus;
import com.jobscheduler.repository.JobRepository;
import com.jobscheduler.repository.WorkerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MetricsService {

    private final JobRepository jobRepository;
    private final WorkerRepository workerRepository;
    private final CurrentUserService currentUserService;

    public MetricsResponse getMetrics() {
        User owner = currentUserService.getCurrentUser();
        Long ownerId = owner.getId();

        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (JobStatus status : JobStatus.values()) {
            byStatus.put(status.name(), jobRepository.countByStatusAndOwnerId(status, ownerId));
        }

        long total = byStatus.values().stream().mapToLong(Long::longValue).sum();
        long activeWorkers = workerRepository.findAll().stream()
                .filter(w -> w.getStatus() == WorkerStatus.ACTIVE)
                .count();

        return new MetricsResponse(
                total,
                byStatus.getOrDefault(JobStatus.QUEUED.name(), 0L),
                byStatus.getOrDefault(JobStatus.SCHEDULED.name(), 0L),
                byStatus.getOrDefault(JobStatus.RUNNING.name(), 0L),
                byStatus.getOrDefault(JobStatus.COMPLETED.name(), 0L),
                byStatus.getOrDefault(JobStatus.RETRY_SCHEDULED.name(), 0L),
                byStatus.getOrDefault(JobStatus.DEAD_LETTER.name(), 0L),
                activeWorkers,
                byStatus
        );
    }
}
