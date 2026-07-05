package com.jobscheduler.entity;

import com.jobscheduler.enums.RetryStrategy;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "queues", indexes = {
        @Index(name = "idx_queue_project", columnList = "project_id"),
        @Index(name = "idx_queue_priority", columnList = "priority")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Queue {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false)
    @Builder.Default
    private Integer priority = 0;

    @Column(name = "concurrency_limit", nullable = false)
    @Builder.Default
    private Integer concurrencyLimit = 1;

    @Column(name = "retry_count", nullable = false)
    @Builder.Default
    private Integer retryCount = 3;

    @Enumerated(EnumType.STRING)
    @Column(name = "retry_strategy", nullable = false, length = 30)
    @Builder.Default
    private RetryStrategy retryStrategy = RetryStrategy.FIXED_DELAY;

    @Column(name = "retry_delay_ms", nullable = false)
    @Builder.Default
    private Long retryDelayMs = 5000L;

    @Column(nullable = false)
    @Builder.Default
    private Boolean paused = false;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @Column(nullable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();

    private Instant updatedAt;

    @OneToMany(mappedBy = "queue", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<Job> jobs = new ArrayList<>();

    @PreUpdate
    public void onUpdate() {
        this.updatedAt = Instant.now();
    }
}
