package com.jobscheduler.controller;

import com.jobscheduler.dto.QueueDtos.QueueRequest;
import com.jobscheduler.dto.QueueDtos.QueueResponse;
import com.jobscheduler.service.QueueService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/projects/{projectId}/queues")
@RequiredArgsConstructor
public class QueueController {

    private final QueueService queueService;

    @PostMapping
    public ResponseEntity<QueueResponse> create(@PathVariable Long projectId, @Valid @RequestBody QueueRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(queueService.create(projectId, request));
    }

    @GetMapping
    public ResponseEntity<Page<QueueResponse>> list(@PathVariable Long projectId,
                                                     @PageableDefault(size = 20) Pageable pageable) {
        return ResponseEntity.ok(queueService.list(projectId, pageable));
    }

    @GetMapping("/{queueId}")
    public ResponseEntity<QueueResponse> get(@PathVariable Long projectId, @PathVariable Long queueId) {
        return ResponseEntity.ok(queueService.get(projectId, queueId));
    }

    @PutMapping("/{queueId}")
    public ResponseEntity<QueueResponse> update(@PathVariable Long projectId, @PathVariable Long queueId,
                                                 @Valid @RequestBody QueueRequest request) {
        return ResponseEntity.ok(queueService.update(projectId, queueId, request));
    }

    @DeleteMapping("/{queueId}")
    public ResponseEntity<Void> delete(@PathVariable Long projectId, @PathVariable Long queueId) {
        queueService.delete(projectId, queueId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{queueId}/pause")
    public ResponseEntity<QueueResponse> pause(@PathVariable Long projectId, @PathVariable Long queueId) {
        return ResponseEntity.ok(queueService.pause(projectId, queueId));
    }

    @PostMapping("/{queueId}/resume")
    public ResponseEntity<QueueResponse> resume(@PathVariable Long projectId, @PathVariable Long queueId) {
        return ResponseEntity.ok(queueService.resume(projectId, queueId));
    }
}
