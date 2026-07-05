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
import com.jobscheduler.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JobServiceTest {

    @Mock private JobRepository jobRepository;
    @Mock private JobExecutionRepository jobExecutionRepository;
    @Mock private JobLogRepository jobLogRepository;
    @Mock private DeadLetterQueueRepository deadLetterQueueRepository;
    @Mock private QueueRepository queueRepository;
    @Mock private ProjectRepository projectRepository;
    @Mock private CurrentUserService currentUserService;

    private JobService jobService;

    private final User owner = User.builder().id(1L).username("alice").build();
    private final Project project = Project.builder().id(100L).name("Proj").owner(owner).build();
    private final Queue queue = Queue.builder().id(10L).name("q").project(project).retryCount(3).build();

    @BeforeEach
    void setUp() {
        jobService = new JobService(jobRepository, jobExecutionRepository, jobLogRepository,
                deadLetterQueueRepository, queueRepository, projectRepository, currentUserService);
        lenientStubs();
    }

    private void lenientStubs() {
        when(currentUserService.getCurrentUser()).thenReturn(owner);
        when(projectRepository.findByIdAndOwnerId(100L, 1L)).thenReturn(Optional.of(project));
        when(queueRepository.findByIdAndProjectId(10L, 100L)).thenReturn(Optional.of(queue));
    }

    @Test
    void create_immediateJob_usesCurrentTimeAsRunAt() {
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> inv.getArgument(0));

        JobRequest request = new JobRequest("send-email", JobType.IMMEDIATE, "{}", null, null, null);
        JobResponse response = jobService.create(100L, 10L, request);

        assertThat(response.status()).isEqualTo(JobStatus.QUEUED);
        assertThat(response.type()).isEqualTo(JobType.IMMEDIATE);
        assertThat(response.runAt()).isNotNull();
    }

    @Test
    void create_delayedJob_withoutRunAt_throws() {
        JobRequest request = new JobRequest("send-email", JobType.DELAYED, "{}", null, null, null);

        assertThatThrownBy(() -> jobService.create(100L, 10L, request))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void create_cronJob_setsScheduledStatus() {
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> inv.getArgument(0));

        JobRequest request = new JobRequest("cron-task", JobType.CRON, "{}", null, null, "*/30 * * * * *");
        JobResponse response = jobService.create(100L, 10L, request);

        assertThat(response.status()).isEqualTo(JobStatus.SCHEDULED);
        assertThat(response.type()).isEqualTo(JobType.CRON);
        assertThat(response.cronExpression()).isEqualTo("*/30 * * * * *");
    }

    @Test
    void create_cronJob_withInvalidExpression_throws() {
        JobRequest request = new JobRequest("bad-cron", JobType.CRON, "{}", null, null, "not-a-cron");

        assertThatThrownBy(() -> jobService.create(100L, 10L, request))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Invalid cron expression");
    }

    @Test
    void create_cronJob_withoutExpression_throws() {
        JobRequest request = new JobRequest("no-cron", JobType.CRON, "{}", null, null, null);

        assertThatThrownBy(() -> jobService.create(100L, 10L, request))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("cronExpression is required");
    }

    @Test
    void createBatch_createsMultipleJobsWithSameBatchId() {
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> inv.getArgument(0));

        BatchJobRequest request = new BatchJobRequest("my-batch", List.of(
                new JobRequest("job-1", JobType.IMMEDIATE, "p1", null, null, null),
                new JobRequest("job-2", JobType.IMMEDIATE, "p2", null, null, null),
                new JobRequest("job-3", JobType.IMMEDIATE, "p3", null, null, null)
        ));

        BatchJobResponse response = jobService.createBatch(100L, 10L, request);

        assertThat(response.totalJobs()).isEqualTo(3);
        assertThat(response.batchId()).isNotNull();
        assertThat(response.jobs()).hasSize(3);
        // All jobs in the batch share the same batchId
        assertThat(response.jobs().stream().map(JobResponse::batchId).distinct().count()).isEqualTo(1);
        verify(jobRepository, times(3)).save(any(Job.class));
    }

    @Test
    void retry_requeuesDeadLetterJob() {
        Job dlqJob = Job.builder().id(1L).status(JobStatus.DEAD_LETTER).queue(queue)
                .attemptCount(3).maxAttempts(3).lastFailureReason("boom").build();

        when(jobRepository.findByIdAndQueueId(1L, 10L)).thenReturn(Optional.of(dlqJob));
        when(jobRepository.save(any(Job.class))).thenAnswer(inv -> inv.getArgument(0));

        JobResponse response = jobService.retry(100L, 10L, 1L);

        assertThat(response.status()).isEqualTo(JobStatus.QUEUED);
        assertThat(response.attemptCount()).isZero();
    }

    @Test
    void retry_throws_whenJobNotDeadLetter() {
        Job runningJob = Job.builder().id(1L).status(JobStatus.RUNNING).queue(queue).build();
        when(jobRepository.findByIdAndQueueId(1L, 10L)).thenReturn(Optional.of(runningJob));

        assertThatThrownBy(() -> jobService.retry(100L, 10L, 1L))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void delete_removesJobAndChildRecords() {
        Job job = Job.builder().id(5L).status(JobStatus.COMPLETED).queue(queue).build();
        when(jobRepository.findByIdAndQueueId(5L, 10L)).thenReturn(Optional.of(job));

        jobService.delete(100L, 10L, 5L);

        verify(deadLetterQueueRepository).deleteByJobId(5L);
        verify(jobExecutionRepository).deleteByJobId(5L);
        verify(jobLogRepository).deleteByJobId(5L);
        verify(jobRepository).delete(job);
    }
}
