package com.jobscheduler.entity;

import com.jobscheduler.enums.JobStatus;
import com.jobscheduler.enums.JobType;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "jobs", indexes = {
        @Index(name = "idx_job_queue", columnList = "queue_id"),
        @Index(name = "idx_job_status", columnList = "status"),
        @Index(name = "idx_job_run_at", columnList = "run_at"),
        @Index(name = "idx_job_status_run_at", columnList = "status, run_at"),
        @Index(name = "idx_job_batch", columnList = "batch_id"),
        @Index(name = "idx_job_cron_parent", columnList = "cron_parent_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Job {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private JobType type;

    @Column(columnDefinition = "TEXT")
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private JobStatus status = JobStatus.QUEUED;

    /** Cron expression for CRON type jobs (e.g. "0 0/5 * * * ?"). */
    @Column(name = "cron_expression", length = 100)
    private String cronExpression;

    /** Groups batch jobs together. */
    @Column(name = "batch_id", length = 60)
    private String batchId;

    /** For CRON jobs – references the original recurring job so we can trace lineage. */
    @Column(name = "cron_parent_id")
    private Long cronParentId;

    /** When this job is eligible to run (immediate = now, delayed/scheduled = future). */
    @Column(name = "run_at", nullable = false)
    @Builder.Default
    private Instant runAt = Instant.now();

    @Column(name = "attempt_count", nullable = false)
    @Builder.Default
    private Integer attemptCount = 0;

    @Column(name = "max_attempts", nullable = false)
    @Builder.Default
    private Integer maxAttempts = 3;

    @Column(name = "claimed_by")
    private String claimedBy;

    @Column(name = "claimed_at")
    private Instant claimedAt;

    @Column(name = "last_failure_reason", length = 2000)
    private String lastFailureReason;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "queue_id", nullable = false)
    private Queue queue;

    @Column(nullable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();

    private Instant updatedAt;

    /** Optimistic lock - used as a secondary safety net alongside the atomic UPDATE claim query. */
    @Version
    @Builder.Default
    private Long version = 0L;

    @PreUpdate
    public void onUpdate() {
        this.updatedAt = Instant.now();
    }
}
