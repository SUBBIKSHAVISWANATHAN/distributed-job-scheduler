package com.jobscheduler.repository;

import com.jobscheduler.entity.WorkerHeartbeat;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface WorkerHeartbeatRepository extends JpaRepository<WorkerHeartbeat, Long> {
    List<WorkerHeartbeat> findByWorkerIdOrderByRecordedAtDesc(Long workerId);
}
