package com.jobscheduler.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

@Entity
@Table(name = "dead_letter_queue", indexes = {
        @Index(name = "idx_dlq_job", columnList = "job_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DeadLetterQueue {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "job_id", nullable = false, unique = true)
    private Job job;

    @Column(name = "final_failure_reason", length = 2000)
    private String finalFailureReason;

    @Column(name = "total_attempts", nullable = false)
    private Integer totalAttempts;

    @Column(name = "moved_at", nullable = false)
    @Builder.Default
    private Instant movedAt = Instant.now();
}
