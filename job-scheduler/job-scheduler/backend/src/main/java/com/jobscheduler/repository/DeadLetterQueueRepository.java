package com.jobscheduler.repository;

import com.jobscheduler.entity.DeadLetterQueue;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeadLetterQueueRepository extends JpaRepository<DeadLetterQueue, Long> {
    Page<DeadLetterQueue> findAllByOrderByMovedAtDesc(Pageable pageable);
    void deleteByJobId(Long jobId);
}
