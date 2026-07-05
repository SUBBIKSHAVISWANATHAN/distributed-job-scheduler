package com.jobscheduler.repository;

import com.jobscheduler.entity.RetryPolicy;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RetryPolicyRepository extends JpaRepository<RetryPolicy, Long> {
    Optional<RetryPolicy> findByQueueId(Long queueId);
}
