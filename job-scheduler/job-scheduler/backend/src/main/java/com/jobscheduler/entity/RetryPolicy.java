package com.jobscheduler.entity;

import com.jobscheduler.enums.RetryStrategy;
import jakarta.persistence.*;
import lombok.*;

/**
 * Optional standalone retry-policy record, kept for auditability / future reuse across queues.
 * The authoritative retry config used at runtime lives on {@link Queue}.
 */
@Entity
@Table(name = "retry_policies")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RetryPolicy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "queue_id", nullable = false, unique = true)
    private Queue queue;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private RetryStrategy strategy;

    @Column(name = "base_delay_ms", nullable = false)
    private Long baseDelayMs;

    @Column(name = "max_attempts", nullable = false)
    private Integer maxAttempts;
}
