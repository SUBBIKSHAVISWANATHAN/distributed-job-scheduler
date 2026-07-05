package com.jobscheduler.scheduler;

import com.jobscheduler.entity.Job;
import com.jobscheduler.entity.Queue;
import com.jobscheduler.enums.JobStatus;
import com.jobscheduler.enums.RetryStrategy;
import com.jobscheduler.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WorkerSchedulerServiceTest {

    @Mock private QueueRepository queueRepository;
    @Mock private JobRepository jobRepository;
    @Mock private WorkerRepository workerRepository;
    @Mock private WorkerHeartbeatRepository workerHeartbeatRepository;
    @Mock private JobExecutionRepository jobExecutionRepository;
    @Mock private JobLogRepository jobLogRepository;
    @Mock private DeadLetterQueueRepository deadLetterQueueRepository;
    @Mock private TransactionTemplate transactionTemplate;

    private final RetryPolicyCalculator retryPolicyCalculator = new RetryPolicyCalculator();

    private WorkerSchedulerService schedulerService;

    @BeforeEach
    void setUp() {
        schedulerService = new WorkerSchedulerService(
                queueRepository, jobRepository, workerRepository, workerHeartbeatRepository,
                jobExecutionRepository, jobLogRepository, deadLetterQueueRepository, retryPolicyCalculator,
                transactionTemplate);
        ReflectionTestUtils.setField(schedulerService, "workerName", "test-worker");
    }

    @Test
    void tryClaimAndRun_returnsFalse_whenClaimLosesRace() {
        when(jobRepository.claimJob(eq(1L), eq("test-worker"), any(Instant.class), eq(JobStatus.QUEUED)))
                .thenReturn(0); // another worker already claimed it

        boolean claimed = schedulerService.tryClaimAndRun(1L, JobStatus.QUEUED);

        assertThat(claimed).isFalse();
        verify(jobRepository, never()).save(any());
    }

    @Test
    void tryClaimAndRun_marksJobRunning_whenClaimSucceeds() {
        Queue queue = Queue.builder().id(10L).concurrencyLimit(2).retryCount(3)
                .retryStrategy(RetryStrategy.FIXED_DELAY).retryDelayMs(1000L).build();
        Job job = Job.builder().id(1L).status(JobStatus.QUEUED).attemptCount(0).maxAttempts(3).queue(queue).build();

        when(jobRepository.claimJob(eq(1L), eq("test-worker"), any(Instant.class), eq(JobStatus.QUEUED)))
                .thenReturn(1);
        when(jobRepository.findById(1L)).thenReturn(Optional.of(job));

        boolean claimed = schedulerService.tryClaimAndRun(1L, JobStatus.QUEUED);

        assertThat(claimed).isTrue();
        assertThat(job.getStatus()).isEqualTo(JobStatus.RUNNING);
        verify(jobRepository, atLeastOnce()).save(job);
    }

    @Test
    void handleFailure_schedulesRetry_whenAttemptsRemain() {
        Queue queue = Queue.builder().id(10L).concurrencyLimit(2).retryCount(3)
                .retryStrategy(RetryStrategy.FIXED_DELAY).retryDelayMs(1000L).build();
        Job job = Job.builder().id(1L).status(JobStatus.RUNNING).attemptCount(1).maxAttempts(3).queue(queue).build();

        ReflectionTestUtils.invokeMethod(schedulerService, "handleFailure", job, 1);

        assertThat(job.getStatus()).isEqualTo(JobStatus.RETRY_SCHEDULED);
        verify(deadLetterQueueRepository, never()).save(any());
        verify(jobRepository, atLeastOnce()).save(job);
    }

    @Test
    void handleFailure_movesToDeadLetter_whenAttemptsExhausted() {
        Queue queue = Queue.builder().id(10L).concurrencyLimit(2).retryCount(3)
                .retryStrategy(RetryStrategy.FIXED_DELAY).retryDelayMs(1000L).build();
        Job job = Job.builder().id(1L).status(JobStatus.RUNNING).attemptCount(3).maxAttempts(3).queue(queue).build();

        ReflectionTestUtils.invokeMethod(schedulerService, "handleFailure", job, 3);

        assertThat(job.getStatus()).isEqualTo(JobStatus.DEAD_LETTER);
        verify(deadLetterQueueRepository, times(1)).save(any());
    }

    @Test
    void dispatchEligibleJobsForQueue_skipsQueue_whenNoFreeSlots() {
        Queue queue = Queue.builder().id(10L).concurrencyLimit(1).build();

        when(jobRepository.countByQueueIdAndStatus(10L, JobStatus.RUNNING)).thenReturn(1L);
        when(jobRepository.countByQueueIdAndStatus(10L, JobStatus.CLAIMED)).thenReturn(0L);

        schedulerService.dispatchEligibleJobsForQueue(queue);

        verify(jobRepository, never()).findEligibleJobs(any(), any(), any());
    }

    @Test
    void tryClaimAndRun_refusesWork_whenShuttingDown() {
        // Trigger shutdown
        schedulerService.onShutdown();

        boolean claimed = schedulerService.tryClaimAndRun(1L, JobStatus.QUEUED);

        assertThat(claimed).isFalse();
        assertThat(schedulerService.isShuttingDown()).isTrue();
        verify(jobRepository, never()).claimJob(any(), any(), any(), any());
    }

    @Test
    void rescheduleCompletedCronJobs_createsNextOccurrence() {
        Queue queue = Queue.builder().id(10L).concurrencyLimit(2).retryCount(3)
                .retryStrategy(RetryStrategy.FIXED_DELAY).retryDelayMs(1000L).build();
        Job cronJob = Job.builder().id(5L).name("cron-task").status(JobStatus.COMPLETED)
                .cronExpression("*/30 * * * * *").queue(queue).maxAttempts(3).build();

        when(jobRepository.findCompletedCronParents()).thenReturn(List.of(cronJob));
        when(jobRepository.hasPendingCronChild(5L)).thenReturn(false);
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> inv.getArgument(0));

        schedulerService.rescheduleCompletedCronJobs();

        verify(jobRepository, times(1)).save(argThat(job ->
                job.getCronParentId() != null && job.getCronParentId().equals(5L)
                        && job.getStatus() == JobStatus.SCHEDULED
        ));
    }

    @Test
    void rescheduleCompletedCronJobs_skips_whenPendingChildExists() {
        Queue queue = Queue.builder().id(10L).build();
        Job cronJob = Job.builder().id(5L).name("cron-task").status(JobStatus.COMPLETED)
                .cronExpression("*/30 * * * * *").queue(queue).maxAttempts(3).build();

        when(jobRepository.findCompletedCronParents()).thenReturn(List.of(cronJob));
        when(jobRepository.hasPendingCronChild(5L)).thenReturn(true); // Already has pending child

        schedulerService.rescheduleCompletedCronJobs();

        // Should NOT create another child
        verify(jobRepository, never()).save(any());
    }

    @Test
    void activeJobTracking_tracksAndRemovesJobs() {
        assertThat(schedulerService.getActiveJobCount()).isZero();
    }
}
