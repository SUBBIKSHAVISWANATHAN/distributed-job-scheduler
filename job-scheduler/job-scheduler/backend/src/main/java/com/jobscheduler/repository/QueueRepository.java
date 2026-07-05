package com.jobscheduler.repository;

import com.jobscheduler.entity.Queue;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface QueueRepository extends JpaRepository<Queue, Long> {
    Page<Queue> findByProjectId(Long projectId, Pageable pageable);
    Optional<Queue> findByIdAndProjectId(Long id, Long projectId);
    List<Queue> findByPausedFalse();
}
