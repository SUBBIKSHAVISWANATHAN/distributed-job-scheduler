package com.jobscheduler.service;

import com.jobscheduler.dto.JobDtos.BatchJobRequest;
import com.jobscheduler.dto.JobDtos.BatchJobResponse;
import com.jobscheduler.dto.JobDtos.JobRequest;
import com.jobscheduler.dto.JobDtos.JobResponse;
import com.jobscheduler.entity.Job;
import com.jobscheduler.entity.Project;
import com.jobscheduler.entity.Queue;
import com.jobscheduler.entity.User;
import com.jobscheduler.enums.JobStatus;
import com.jobscheduler.enums.JobType;
import com.jobscheduler.exception.BadRequestException;
import com.jobscheduler.exception.ResourceNotFoundException;
import com.jobscheduler.repository.JobRepository;
import com.jobscheduler.repository.JobExecutionRepository;
import com.jobscheduler.repository.JobLogRepository;
import com.jobscheduler.repository.DeadLetterQueueRepository;
import com.jobscheduler.repository.ProjectRepository;
import com.jobscheduler.repository.QueueRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class JobService {

    private final JobRepository jobRepository;
    private final JobExecutionRepository jobExecutionRepository;
    private final JobLogRepository jobLogRepository;
    private final DeadLetterQueueRepository deadLetterQueueRepository;
    private final QueueRepository queueRepository;
    private final ProjectRepository projectRepository;
    private final CurrentUserService currentUserService;

    public JobResponse create(Long projectId, Long queueId, JobRequest request) {
        Queue queue = getOwnedQueue(projectId, queueId);

        Instant runAt;
        JobStatus initialStatus;

        switch (request.type()) {
            case IMMEDIATE -> {
                runAt = Instant.now();
                initialStatus = JobStatus.QUEUED;
            }
            case DELAYED, SCHEDULED -> {
                if (request.runAt() == null) {
                    throw new BadRequestException("runAt is required for DELAYED and SCHEDULED jobs");
                }
                runAt = request.runAt();
                initialStatus = runAt.isAfter(Instant.now()) ? JobStatus.SCHEDULED : JobStatus.QUEUED;
            }
            case CRON -> {
                if (request.cronExpression() == null || request.cronExpression().isBlank()) {
                    throw new BadRequestException("cronExpression is required for CRON jobs");
                }
                if (!CronExpression.isValidExpression(request.cronExpression())) {
                    throw new BadRequestException("Invalid cron expression: " + request.cronExpression());
                }
                CronExpression cron = CronExpression.parse(request.cronExpression());
                LocalDateTime next = cron.next(LocalDateTime.now(ZoneOffset.UTC));
                if (next == null) {
                    throw new BadRequestException("Cron expression has no upcoming execution time");
                }
                runAt = next.toInstant(ZoneOffset.UTC);
                initialStatus = JobStatus.SCHEDULED;
            }
            case BATCH -> {
                // Single BATCH-type job created as part of a batch (batchId set externally).
                runAt = Instant.now();
                initialStatus = JobStatus.QUEUED;
            }
            default -> throw new BadRequestException("Unsupported job type: " + request.type());
        }

        Job job = Job.builder()
                .name(request.name())
                .type(request.type())
                .payload(request.payload())
                .status(initialStatus)
                .cronExpression(request.cronExpression())
                .runAt(runAt)
                .maxAttempts(request.maxAttempts() == null ? queue.getRetryCount() + 1 : request.maxAttempts())
                .queue(queue)
                .build();
        jobRepository.save(job);
        return toResponse(job);
    }

    /** Creates a batch of jobs atomically, all linked by the same batchId. */
    public BatchJobResponse createBatch(Long projectId, Long queueId, BatchJobRequest request) {
        Queue queue = getOwnedQueue(projectId, queueId);
        String batchId = UUID.randomUUID().toString().substring(0, 8);

        List<JobResponse> responses = new ArrayList<>();
        for (JobRequest jobReq : request.jobs()) {
            Instant runAt = jobReq.type() == JobType.IMMEDIATE || jobReq.runAt() == null
                    ? Instant.now()
                    : jobReq.runAt();

            Job job = Job.builder()
                    .name(jobReq.name())
                    .type(JobType.BATCH)
                    .payload(jobReq.payload())
                    .status(JobStatus.QUEUED)
                    .batchId(batchId)
                    .runAt(runAt)
                    .maxAttempts(jobReq.maxAttempts() == null ? queue.getRetryCount() + 1 : jobReq.maxAttempts())
                    .queue(queue)
                    .build();
            jobRepository.save(job);
            responses.add(toResponse(job));
        }

        return new BatchJobResponse(batchId, responses.size(), responses);
    }

    @Transactional(readOnly = true)
    public Page<JobResponse> list(Long projectId, Long queueId, JobStatus statusFilter, Pageable pageable) {
        getOwnedQueue(projectId, queueId);
        Page<Job> page = statusFilter == null
                ? jobRepository.findByQueueId(queueId, pageable)
                : jobRepository.findByQueueIdAndStatus(queueId, statusFilter, pageable);
        return page.map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public JobResponse get(Long projectId, Long queueId, Long jobId) {
        return toResponse(getOwnedJob(projectId, queueId, jobId));
    }

    public JobResponse update(Long projectId, Long queueId, Long jobId, JobRequest request) {
        Job job = getOwnedJob(projectId, queueId, jobId);
        if (job.getStatus() != JobStatus.QUEUED && job.getStatus() != JobStatus.SCHEDULED) {
            throw new BadRequestException("Only QUEUED or SCHEDULED jobs can be updated");
        }
        job.setName(request.name());
        job.setType(request.type());
        job.setPayload(request.payload());
        if (request.type() == JobType.CRON && request.cronExpression() != null) {
            if (!CronExpression.isValidExpression(request.cronExpression())) {
                throw new BadRequestException("Invalid cron expression: " + request.cronExpression());
            }
            job.setCronExpression(request.cronExpression());
        }
        if (request.type() != JobType.IMMEDIATE && request.runAt() != null) {
            job.setRunAt(request.runAt());
        }
        if (request.maxAttempts() != null) {
            job.setMaxAttempts(request.maxAttempts());
        }
        jobRepository.save(job);
        return toResponse(job);
    }

    public void delete(Long projectId, Long queueId, Long jobId) {
        Job job = getOwnedJob(projectId, queueId, jobId);
        // Delete child records first to avoid FK constraint violations
        try {
            deadLetterQueueRepository.deleteByJobId(jobId);
            jobExecutionRepository.deleteByJobId(jobId);
            jobLogRepository.deleteByJobId(jobId);
            jobRepository.delete(job);
            jobRepository.flush(); // force immediate SQL execution to catch errors
        } catch (Exception e) {
            log.warn("Delete job {} failed, attempting fresh lookup: {}", jobId, e.getMessage());
            // Re-fetch to get latest version (optimistic lock may have changed)
            Job freshJob = jobRepository.findById(jobId)
                    .orElseThrow(() -> new ResourceNotFoundException("Job already deleted: " + jobId));
            deadLetterQueueRepository.deleteByJobId(jobId);
            jobExecutionRepository.deleteByJobId(jobId);
            jobLogRepository.deleteByJobId(jobId);
            jobRepository.delete(freshJob);
        }
    }

    /** Manually re-queues a FAILED / DEAD_LETTER job for another attempt. */
    public JobResponse retry(Long projectId, Long queueId, Long jobId) {
        Job job = getOwnedJob(projectId, queueId, jobId);
        if (job.getStatus() != JobStatus.DEAD_LETTER) {
            throw new BadRequestException("Only DEAD_LETTER jobs can be manually retried");
        }
        // CRITICAL: Remove existing DLQ entry first, otherwise the unique constraint
        // on job_id will cause an exception when the job fails again and tries to
        // insert a new DLQ entry — resulting in an infinite QUEUED→RUNNING loop.
        deadLetterQueueRepository.deleteByJobId(jobId);

        job.setStatus(JobStatus.QUEUED);
        job.setRunAt(Instant.now());
        job.setClaimedBy(null);
        job.setClaimedAt(null);
        job.setAttemptCount(0);
        job.setMaxAttempts(job.getQueue().getRetryCount() + 1); // refresh from queue config
        job.setLastFailureReason(null);
        jobRepository.save(job);
        return toResponse(job);
    }

    private Project getOwnedProject(Long projectId) {
        User owner = currentUserService.getCurrentUser();
        return projectRepository.findByIdAndOwnerId(projectId, owner.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Project not found: " + projectId));
    }

    private Queue getOwnedQueue(Long projectId, Long queueId) {
        getOwnedProject(projectId);
        return queueRepository.findByIdAndProjectId(queueId, projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Queue not found: " + queueId));
    }

    private Job getOwnedJob(Long projectId, Long queueId, Long jobId) {
        getOwnedQueue(projectId, queueId);
        return jobRepository.findByIdAndQueueId(jobId, queueId)
                .orElseThrow(() -> new ResourceNotFoundException("Job not found: " + jobId));
    }

    private JobResponse toResponse(Job job) {
        return new JobResponse(
                job.getId(),
                job.getName(),
                job.getType(),
                job.getPayload(),
                job.getStatus(),
                job.getRunAt(),
                job.getAttemptCount(),
                job.getMaxAttempts(),
                job.getClaimedBy(),
                job.getClaimedAt(),
                job.getLastFailureReason(),
                job.getQueue().getId(),
                job.getCronExpression(),
                job.getBatchId(),
                job.getCronParentId(),
                job.getCreatedAt(),
                job.getUpdatedAt()
        );
    }
}
