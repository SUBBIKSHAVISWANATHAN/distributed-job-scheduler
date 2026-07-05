package com.jobscheduler.controller;

import com.jobscheduler.dto.JobDtos.BatchJobRequest;
import com.jobscheduler.dto.JobDtos.BatchJobResponse;
import com.jobscheduler.dto.JobDtos.JobRequest;
import com.jobscheduler.dto.JobDtos.JobResponse;
import com.jobscheduler.enums.JobStatus;
import com.jobscheduler.service.JobService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/projects/{projectId}/queues/{queueId}/jobs")
@RequiredArgsConstructor
public class JobController {

    private final JobService jobService;

    @PostMapping
    public ResponseEntity<JobResponse> create(@PathVariable Long projectId, @PathVariable Long queueId,
                                               @Valid @RequestBody JobRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(jobService.create(projectId, queueId, request));
    }

    /** Create a batch of jobs in one call. All jobs share the same auto-generated batchId. */
    @PostMapping("/batch")
    public ResponseEntity<BatchJobResponse> createBatch(@PathVariable Long projectId, @PathVariable Long queueId,
                                                         @Valid @RequestBody BatchJobRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(jobService.createBatch(projectId, queueId, request));
    }

    @GetMapping
    public ResponseEntity<Page<JobResponse>> list(@PathVariable Long projectId, @PathVariable Long queueId,
                                                   @RequestParam(required = false) JobStatus status,
                                                   @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(jobService.list(projectId, queueId, status, pageable));
    }

    @GetMapping("/{jobId}")
    public ResponseEntity<JobResponse> get(@PathVariable Long projectId, @PathVariable Long queueId,
                                            @PathVariable Long jobId) {
        return ResponseEntity.ok(jobService.get(projectId, queueId, jobId));
    }

    @PutMapping("/{jobId}")
    public ResponseEntity<JobResponse> update(@PathVariable Long projectId, @PathVariable Long queueId,
                                               @PathVariable Long jobId, @Valid @RequestBody JobRequest request) {
        return ResponseEntity.ok(jobService.update(projectId, queueId, jobId, request));
    }

    @DeleteMapping("/{jobId}")
    public ResponseEntity<Void> delete(@PathVariable Long projectId, @PathVariable Long queueId,
                                        @PathVariable Long jobId) {
        jobService.delete(projectId, queueId, jobId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{jobId}/retry")
    public ResponseEntity<JobResponse> retry(@PathVariable Long projectId, @PathVariable Long queueId,
                                              @PathVariable Long jobId) {
        return ResponseEntity.ok(jobService.retry(projectId, queueId, jobId));
    }
}
