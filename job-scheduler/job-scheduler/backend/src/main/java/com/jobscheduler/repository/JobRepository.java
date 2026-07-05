package com.jobscheduler.repository;

import com.jobscheduler.entity.Job;
import com.jobscheduler.enums.JobStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface JobRepository extends JpaRepository<Job, Long> {

    Page<Job> findByQueueId(Long queueId, Pageable pageable);

    Page<Job> findByQueueIdAndStatus(Long queueId, JobStatus status, Pageable pageable);

    Page<Job> findByStatus(JobStatus status, Pageable pageable);

    long countByQueueIdAndStatus(Long queueId, JobStatus status);

    long countByStatus(JobStatus status);

    @Query("SELECT COUNT(j) FROM Job j WHERE j.status = :status AND j.queue.project.owner.id = :ownerId")
    long countByStatusAndOwnerId(@Param("status") JobStatus status, @Param("ownerId") Long ownerId);

    List<Job> findByBatchId(String batchId);

    /**
     * Finds completed CRON jobs that need their next occurrence scheduled.
     * A CRON job whose last occurrence has completed (or failed permanently) but has no pending
     * next occurrence should be picked up by the cron scheduler.
     */
    @Query("SELECT j FROM Job j WHERE j.type = com.jobscheduler.enums.JobType.CRON " +
            "AND j.cronExpression IS NOT NULL AND j.cronParentId IS NULL " +
            "AND j.status IN (com.jobscheduler.enums.JobStatus.COMPLETED, com.jobscheduler.enums.JobStatus.DEAD_LETTER)")
    List<Job> findCompletedCronParents();

    /** Check if a cron parent already has a pending child (QUEUED, SCHEDULED, CLAIMED, RUNNING, RETRY_SCHEDULED). */
    @Query("SELECT COUNT(j) > 0 FROM Job j WHERE j.cronParentId = :parentId " +
            "AND j.status IN (com.jobscheduler.enums.JobStatus.QUEUED, com.jobscheduler.enums.JobStatus.SCHEDULED, " +
            "com.jobscheduler.enums.JobStatus.CLAIMED, com.jobscheduler.enums.JobStatus.RUNNING, " +
            "com.jobscheduler.enums.JobStatus.RETRY_SCHEDULED)")
    boolean hasPendingCronChild(@Param("parentId") Long parentId);

    /**
     * Finds candidate jobs that are eligible to run for a given queue, ordered oldest-first.
     * This is a read-only lookup; the actual claim happens atomically via {@link #claimJob}.
     */
    @Query("SELECT j FROM Job j WHERE j.queue.id = :queueId AND j.status IN :statuses " +
            "AND j.runAt <= :now ORDER BY j.runAt ASC")
    List<Job> findEligibleJobs(@Param("queueId") Long queueId,
                                @Param("statuses") List<JobStatus> statuses,
                                @Param("now") Instant now);

    /**
     * Atomically claims a single job by flipping its status from an eligible state to CLAIMED,
     * only if it is still in the expected status. This conditional UPDATE guarantees exactly-once
     * claiming even when multiple worker threads / instances poll concurrently - no two workers can
     * ever have the UPDATE affect the same row, because the WHERE clause re-checks status atomically
     * at the database level.
     */
    @Modifying
    @Transactional
    @Query("UPDATE Job j SET j.status = com.jobscheduler.enums.JobStatus.CLAIMED, " +
            "j.claimedBy = :workerName, j.claimedAt = :now " +
            "WHERE j.id = :jobId AND j.status = :expectedStatus")
    int claimJob(@Param("jobId") Long jobId,
                 @Param("workerName") String workerName,
                 @Param("now") Instant now,
                 @Param("expectedStatus") JobStatus expectedStatus);

    Optional<Job> findByIdAndQueueId(Long id, Long queueId);
}
