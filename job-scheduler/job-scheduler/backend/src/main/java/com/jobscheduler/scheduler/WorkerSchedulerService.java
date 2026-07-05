package com.jobscheduler.scheduler;

import com.jobscheduler.entity.*;
import com.jobscheduler.enums.JobStatus;
import com.jobscheduler.enums.JobType;
import com.jobscheduler.enums.WorkerStatus;
import com.jobscheduler.repository.*;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The heart of the distributed job scheduler.
 *
 * Responsibilities:
 *  - Poll all non-paused queues, ordered by priority.
 *  - Atomically claim eligible jobs (thread-safe via a conditional UPDATE at the DB level, so
 *    multiple worker threads/instances can poll concurrently without double-claiming).
 *  - Respect each queue's concurrency limit.
 *  - Execute jobs asynchronously, track duration, and record execution logs.
 *  - Retry failed jobs according to the queue's configured retry strategy.
 *  - Move permanently failed jobs into the Dead Letter Queue.
 *  - Promote SCHEDULED → QUEUED when their runAt time arrives.
 *  - Re-schedule completed CRON jobs for their next occurrence.
 *  - Emit periodic worker heartbeats.
 *  - Support graceful shutdown (finish running jobs, stop accepting new ones).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class WorkerSchedulerService {

    private final QueueRepository queueRepository;
    private final JobRepository jobRepository;
    private final WorkerRepository workerRepository;
    private final WorkerHeartbeatRepository workerHeartbeatRepository;
    private final JobExecutionRepository jobExecutionRepository;
    private final JobLogRepository jobLogRepository;
    private final DeadLetterQueueRepository deadLetterQueueRepository;
    private final RetryPolicyCalculator retryPolicyCalculator;
    private final TransactionTemplate transactionTemplate;

    @Value("${scheduler.worker-name}")
    private String workerName;

    /** Tracks jobs currently being executed by this worker for graceful shutdown. */
    private final Set<Long> activeJobIds = ConcurrentHashMap.newKeySet();

    /** Flag set to true during shutdown to prevent new job claims. */
    private final AtomicBoolean shuttingDown = new AtomicBoolean(false);

    /**
     * Main poll loop. Runs on a fixed delay so a slow cycle never overlaps itself.
     */
    @Scheduled(fixedDelayString = "${scheduler.poll-interval-ms}")
    public void pollAndDispatch() {
        if (shuttingDown.get()) return;
        try {
            // Promote SCHEDULED jobs whose runAt time has arrived
            promoteScheduledJobs();

            // Re-schedule completed CRON jobs
            rescheduleCompletedCronJobs();

            List<Queue> activeQueues = queueRepository.findByPausedFalse();
            activeQueues.sort(Comparator.comparing(Queue::getPriority).reversed());

            for (Queue queue : activeQueues) {
                if (shuttingDown.get()) break;
                dispatchEligibleJobsForQueue(queue);
            }
        } catch (Exception e) {
            log.error("Worker poll cycle failed: {}", e.getMessage(), e);
        }
    }

    /**
     * Promotes SCHEDULED jobs to QUEUED when their runAt time has arrived.
     * This allows delayed, scheduled, and cron jobs to become eligible for worker claiming.
     */
    @Transactional
    public void promoteScheduledJobs() {
        List<Queue> queues = queueRepository.findByPausedFalse();
        for (Queue queue : queues) {
            List<Job> scheduledJobs = jobRepository.findEligibleJobs(
                    queue.getId(), List.of(JobStatus.SCHEDULED), Instant.now());
            for (Job job : scheduledJobs) {
                job.setStatus(JobStatus.QUEUED);
                jobRepository.save(job);
                logEvent(job, "INFO", "SCHEDULED → QUEUED: runAt time arrived");
            }
        }
    }

    /**
     * Re-schedules completed CRON jobs. When a CRON parent job completes, this method creates
     * the next occurrence as a child job with the same cron expression, queue, and payload.
     */
    @Transactional
    public void rescheduleCompletedCronJobs() {
        List<Job> completedCronJobs = jobRepository.findCompletedCronParents();
        for (Job cronJob : completedCronJobs) {
            try {
                if (jobRepository.hasPendingCronChild(cronJob.getId())) {
                    continue; // Already has a pending child
                }

                CronExpression cron = CronExpression.parse(cronJob.getCronExpression());
                LocalDateTime nextRun = cron.next(LocalDateTime.now(ZoneOffset.UTC));
                if (nextRun == null) {
                    log.info("CRON job {} has no more scheduled runs", cronJob.getId());
                    continue;
                }

                Job nextJob = Job.builder()
                        .name(cronJob.getName())
                        .type(JobType.CRON)
                        .payload(cronJob.getPayload())
                        .cronExpression(cronJob.getCronExpression())
                        .cronParentId(cronJob.getId())
                        .status(JobStatus.SCHEDULED)
                        .runAt(nextRun.toInstant(ZoneOffset.UTC))
                        .maxAttempts(cronJob.getMaxAttempts())
                        .queue(cronJob.getQueue())
                        .build();
                jobRepository.save(nextJob);
                logEvent(nextJob, "INFO", "CRON job scheduled for " + nextRun +
                        " (parent: " + cronJob.getId() + ")");
            } catch (Exception e) {
                log.error("Failed to reschedule CRON job {}: {}", cronJob.getId(), e.getMessage());
            }
        }
    }

    /**
     * Periodic heartbeat so the dashboard can show which workers are alive.
     */
    @Scheduled(fixedDelayString = "${scheduler.heartbeat-interval-ms}")
    @Transactional
    public void sendHeartbeat() {
        Worker worker = workerRepository.findByName(workerName)
                .orElseGet(() -> workerRepository.save(Worker.builder()
                        .name(workerName)
                        .status(WorkerStatus.ACTIVE)
                        .build()));

        worker.setStatus(shuttingDown.get() ? WorkerStatus.OFFLINE : WorkerStatus.ACTIVE);
        worker.setLastSeen(Instant.now());
        workerRepository.save(worker);

        workerHeartbeatRepository.save(WorkerHeartbeat.builder()
                .worker(worker)
                .status(worker.getStatus())
                .recordedAt(Instant.now())
                .build());
    }

    @Transactional
    public void dispatchEligibleJobsForQueue(Queue queue) {
        long running = jobRepository.countByQueueIdAndStatus(queue.getId(), JobStatus.RUNNING)
                + jobRepository.countByQueueIdAndStatus(queue.getId(), JobStatus.CLAIMED);

        long freeSlots = queue.getConcurrencyLimit() - running;
        if (freeSlots <= 0) {
            return;
        }

        List<Job> candidates = jobRepository.findEligibleJobs(
                queue.getId(),
                List.of(JobStatus.QUEUED, JobStatus.RETRY_SCHEDULED),
                Instant.now());

        int claimed = 0;
        for (Job candidate : candidates) {
            if (claimed >= freeSlots || shuttingDown.get()) {
                break;
            }
            if (tryClaimAndRun(candidate.getId(), candidate.getStatus())) {
                claimed++;
            }
        }
    }

    /**
     * Attempts to atomically claim a job. Returns true if this worker won the claim race.
     * Because {@link JobRepository#claimJob} is a conditional UPDATE (only succeeds if the row is
     * still in the expected status), concurrent workers can safely race on the same candidate list
     * without ever double-executing a job.
     */
    @Transactional
    public boolean tryClaimAndRun(Long jobId, JobStatus expectedStatus) {
        if (shuttingDown.get()) return false;

        int updated = jobRepository.claimJob(jobId, workerName, Instant.now(), expectedStatus);
        if (updated == 0) {
            return false;
        }

        Job job = jobRepository.findById(jobId).orElse(null);
        if (job == null) {
            return false;
        }

        job.setStatus(JobStatus.RUNNING);
        jobRepository.save(job);
        logEvent(job, "INFO", "Job claimed by " + workerName + " and set to RUNNING");

        activeJobIds.add(jobId);
        executeJobAsync(jobId);
        return true;
    }

    /**
     * Executes the job "work" outside of the claiming transaction so a long-running job doesn't
     * hold a DB transaction open. In a real production system, execution would dispatch to
     * HTTP endpoints, shell commands, or message queues based on job payload.
     */
    @Async
    public void executeJobAsync(Long jobId) {
        try {
            Instant start = Instant.now();
            Job job = jobRepository.findById(jobId).orElse(null);
            if (job == null) {
                activeJobIds.remove(jobId);
                return;
            }

            boolean success;
            String failureReason = null;
            try {
                success = simulateExecution(job);
                if (!success) {
                    failureReason = "Simulated execution failure";
                }
            } catch (Exception e) {
                success = false;
                failureReason = e.getMessage();
            }

            Instant end = Instant.now();
            final boolean finalSuccess = success;
            final String finalFailureReason = failureReason;
            transactionTemplate.executeWithoutResult(status ->
                    recordExecutionAndAdvance(jobId, start, end, finalSuccess, finalFailureReason)
            );
        } catch (Exception e) {
            log.error("Failed to execute job {}: {}", jobId, e.getMessage(), e);
            try {
                transactionTemplate.executeWithoutResult(status -> {
                    Job job = jobRepository.findById(jobId).orElse(null);
                    if (job != null && job.getStatus() == JobStatus.RUNNING) {
                        job.setStatus(JobStatus.QUEUED);
                        job.setClaimedBy(null);
                        job.setLastFailureReason("Internal error: " + e.getMessage());
                        jobRepository.save(job);
                    }
                });
            } catch (Exception fallbackEx) {
                log.error("Fallback also failed for job {}: {}", jobId, fallbackEx.getMessage());
            }
        } finally {
            activeJobIds.remove(jobId);
        }
    }

    /**
     * Simulates job execution. Jobs whose payload contains "fail" always fail (useful for demoing
     * retry/DLQ behavior); otherwise jobs succeed with a high probability.
     */
    private boolean simulateExecution(Job job) throws InterruptedException {
        Thread.sleep(200 + ThreadLocalRandom.current().nextInt(300));
        if (job.getPayload() != null && job.getPayload().toLowerCase().contains("fail")) {
            return false;
        }
        return ThreadLocalRandom.current().nextInt(100) < 85;
    }

    @Transactional
    public void recordExecutionAndAdvance(Long jobId, Instant start, Instant end, boolean success, String failureReason) {
        Job job = jobRepository.findById(jobId).orElse(null);
        if (job == null) {
            return;
        }

        int attemptNumber = job.getAttemptCount() + 1;
        job.setAttemptCount(attemptNumber);

        jobExecutionRepository.save(JobExecution.builder()
                .job(job)
                .workerName(workerName)
                .attemptNumber(attemptNumber)
                .startTime(start)
                .endTime(end)
                .durationMs(end.toEpochMilli() - start.toEpochMilli())
                .outcome(success ? "SUCCESS" : "FAILURE")
                .failureReason(failureReason)
                .build());

        if (success) {
            job.setStatus(JobStatus.COMPLETED);
            job.setClaimedBy(null);
            jobRepository.save(job);
            logEvent(job, "INFO", "Job completed successfully on attempt " + attemptNumber);
            return;
        }

        job.setLastFailureReason(failureReason);
        handleFailure(job, attemptNumber);
    }

    /**
     * Decides whether a failed job should be retried (per the queue's retry strategy) or moved to
     * the Dead Letter Queue once attempts are exhausted.
     */
    private void handleFailure(Job job, int attemptNumber) {
        Queue queue = job.getQueue();
        if (attemptNumber >= job.getMaxAttempts()) {
            job.setStatus(JobStatus.DEAD_LETTER);
            job.setClaimedBy(null);
            jobRepository.save(job);

            deadLetterQueueRepository.save(DeadLetterQueue.builder()
                    .job(job)
                    .finalFailureReason(job.getLastFailureReason())
                    .totalAttempts(attemptNumber)
                    .movedAt(Instant.now())
                    .build());

            logEvent(job, "ERROR", "Job exhausted " + attemptNumber + " attempts, moved to Dead Letter Queue");
            return;
        }

        long delayMs = retryPolicyCalculator.computeDelayMs(queue.getRetryStrategy(), queue.getRetryDelayMs(), attemptNumber);
        job.setStatus(JobStatus.RETRY_SCHEDULED);
        job.setClaimedBy(null);
        job.setRunAt(Instant.now().plusMillis(delayMs));
        jobRepository.save(job);

        logEvent(job, "WARN", "Job attempt " + attemptNumber + " failed, retry scheduled in " + delayMs + "ms");
    }

    private void logEvent(Job job, String level, String message) {
        jobLogRepository.save(JobLog.builder()
                .job(job)
                .level(level)
                .message(message)
                .createdAt(Instant.now())
                .build());
    }

    // ─── Graceful Shutdown ──────────────────────────────────────────────────────

    /**
     * Graceful shutdown handler. When the JVM receives a SIGTERM or the application context closes:
     *  1. Sets the shuttingDown flag to stop accepting new job claims.
     *  2. Waits up to 30 seconds for all actively executing jobs to finish.
     *  3. Marks the worker as OFFLINE in the database.
     * This ensures no job is left in RUNNING state with a dead worker.
     */
    @PreDestroy
    public void onShutdown() {
        log.info("⏳ Graceful shutdown initiated for worker '{}'. Active jobs: {}", workerName, activeJobIds.size());
        shuttingDown.set(true);

        // Wait for active jobs to complete (up to 30s)
        int waitSeconds = 30;
        long deadline = System.currentTimeMillis() + waitSeconds * 1000L;
        while (!activeJobIds.isEmpty() && System.currentTimeMillis() < deadline) {
            log.info("   Waiting for {} active job(s) to finish: {}", activeJobIds.size(), activeJobIds);
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }

        if (!activeJobIds.isEmpty()) {
            log.warn("⚠ Shutdown timeout – {} job(s) still running: {}", activeJobIds.size(), activeJobIds);
            // Reset stuck jobs to QUEUED so they can be picked up by another worker
            for (Long jobId : activeJobIds) {
                try {
                    transactionTemplate.executeWithoutResult(status -> {
                        Job job = jobRepository.findById(jobId).orElse(null);
                        if (job != null && job.getStatus() == JobStatus.RUNNING) {
                            job.setStatus(JobStatus.QUEUED);
                            job.setClaimedBy(null);
                            job.setLastFailureReason("Worker shutdown before completion");
                            jobRepository.save(job);
                            logEvent(job, "WARN", "Job reset to QUEUED due to worker shutdown");
                        }
                    });
                } catch (Exception e) {
                    log.error("Failed to reset job {} during shutdown: {}", jobId, e.getMessage());
                }
            }
        }

        // Mark worker as OFFLINE
        try {
            transactionTemplate.executeWithoutResult(status -> {
                workerRepository.findByName(workerName).ifPresent(worker -> {
                    worker.setStatus(WorkerStatus.OFFLINE);
                    worker.setLastSeen(Instant.now());
                    workerRepository.save(worker);
                });
            });
        } catch (Exception e) {
            log.error("Failed to mark worker offline: {}", e.getMessage());
        }

        log.info("✅ Worker '{}' shutdown complete.", workerName);
    }

    /** Exposed for health checks / dashboard. */
    public int getActiveJobCount() {
        return activeJobIds.size();
    }

    public boolean isShuttingDown() {
        return shuttingDown.get();
    }
}
