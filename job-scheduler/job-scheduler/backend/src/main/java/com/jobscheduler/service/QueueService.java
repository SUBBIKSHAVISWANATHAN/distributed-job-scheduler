package com.jobscheduler.service;

import com.jobscheduler.dto.QueueDtos.QueueRequest;
import com.jobscheduler.dto.QueueDtos.QueueResponse;
import com.jobscheduler.entity.Project;
import com.jobscheduler.entity.Queue;
import com.jobscheduler.entity.User;
import com.jobscheduler.enums.RetryStrategy;
import com.jobscheduler.exception.ResourceNotFoundException;
import com.jobscheduler.repository.ProjectRepository;
import com.jobscheduler.repository.QueueRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class QueueService {

    private final QueueRepository queueRepository;
    private final ProjectRepository projectRepository;
    private final CurrentUserService currentUserService;

    public QueueResponse create(Long projectId, QueueRequest request) {
        Project project = getOwnedProject(projectId);
        Queue queue = Queue.builder()
                .name(request.name())
                .priority(request.priority())
                .concurrencyLimit(request.concurrencyLimit())
                .retryCount(request.retryCount())
                .retryStrategy(request.retryStrategy() == null ? RetryStrategy.FIXED_DELAY : request.retryStrategy())
                .retryDelayMs(request.retryDelayMs() == null ? 5000L : request.retryDelayMs())
                .project(project)
                .build();
        queueRepository.save(queue);
        return toResponse(queue);
    }

    @Transactional(readOnly = true)
    public Page<QueueResponse> list(Long projectId, Pageable pageable) {
        getOwnedProject(projectId);
        return queueRepository.findByProjectId(projectId, pageable).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public QueueResponse get(Long projectId, Long queueId) {
        return toResponse(getOwnedQueue(projectId, queueId));
    }

    public QueueResponse update(Long projectId, Long queueId, QueueRequest request) {
        Queue queue = getOwnedQueue(projectId, queueId);
        queue.setName(request.name());
        queue.setPriority(request.priority());
        queue.setConcurrencyLimit(request.concurrencyLimit());
        queue.setRetryCount(request.retryCount());
        if (request.retryStrategy() != null) {
            queue.setRetryStrategy(request.retryStrategy());
        }
        if (request.retryDelayMs() != null) {
            queue.setRetryDelayMs(request.retryDelayMs());
        }
        queueRepository.save(queue);
        return toResponse(queue);
    }

    public void delete(Long projectId, Long queueId) {
        Queue queue = getOwnedQueue(projectId, queueId);
        queueRepository.delete(queue);
    }

    public QueueResponse pause(Long projectId, Long queueId) {
        Queue queue = getOwnedQueue(projectId, queueId);
        queue.setPaused(true);
        queueRepository.save(queue);
        return toResponse(queue);
    }

    public QueueResponse resume(Long projectId, Long queueId) {
        Queue queue = getOwnedQueue(projectId, queueId);
        queue.setPaused(false);
        queueRepository.save(queue);
        return toResponse(queue);
    }

    private Project getOwnedProject(Long projectId) {
        User owner = currentUserService.getCurrentUser();
        return projectRepository.findByIdAndOwnerId(projectId, owner.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Project not found: " + projectId));
    }

    private Queue getOwnedQueue(Long projectId, Long queueId) {
        getOwnedProject(projectId);
        return queueRepository.findByIdAndProjectId(queueId, projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Queue not found: " + queueId));
    }

    private QueueResponse toResponse(Queue queue) {
        return new QueueResponse(
                queue.getId(),
                queue.getName(),
                queue.getPriority(),
                queue.getConcurrencyLimit(),
                queue.getRetryCount(),
                queue.getRetryStrategy(),
                queue.getRetryDelayMs(),
                queue.getPaused(),
                queue.getProject().getId(),
                queue.getCreatedAt(),
                queue.getUpdatedAt(),
                queue.getJobs() == null ? 0 : queue.getJobs().size()
        );
    }
}
