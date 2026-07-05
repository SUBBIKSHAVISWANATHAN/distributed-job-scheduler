package com.jobscheduler.repository;

import com.jobscheduler.entity.JobExecution;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface JobExecutionRepository extends JpaRepository<JobExecution, Long> {
    List<JobExecution> findByJobIdOrderByStartTimeDesc(Long jobId);
    void deleteByJobId(Long jobId);
}
