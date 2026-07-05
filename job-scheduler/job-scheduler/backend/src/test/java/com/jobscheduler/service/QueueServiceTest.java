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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class QueueServiceTest {

    @Mock private QueueRepository queueRepository;
    @Mock private ProjectRepository projectRepository;
    @Mock private CurrentUserService currentUserService;

    private QueueService queueService;

    private final User owner = User.builder().id(1L).username("alice").build();
    private final Project project = Project.builder().id(100L).name("Proj").owner(owner).build();

    @BeforeEach
    void setUp() {
        queueService = new QueueService(queueRepository, projectRepository, currentUserService);
    }

    @Test
    void create_savesQueue_whenProjectOwnedByUser() {
        when(currentUserService.getCurrentUser()).thenReturn(owner);
        when(projectRepository.findByIdAndOwnerId(100L, 1L)).thenReturn(Optional.of(project));
        when(queueRepository.save(any(Queue.class))).thenAnswer(inv -> inv.getArgument(0));

        QueueRequest request = new QueueRequest("emails", 5, 3, 3, RetryStrategy.EXPONENTIAL_BACKOFF, 2000L);
        QueueResponse response = queueService.create(100L, request);

        assertThat(response.name()).isEqualTo("emails");
        assertThat(response.retryStrategy()).isEqualTo(RetryStrategy.EXPONENTIAL_BACKOFF);
        verify(queueRepository).save(any(Queue.class));
    }

    @Test
    void create_throws_whenProjectNotOwnedByUser() {
        when(currentUserService.getCurrentUser()).thenReturn(owner);
        when(projectRepository.findByIdAndOwnerId(100L, 1L)).thenReturn(Optional.empty());

        QueueRequest request = new QueueRequest("emails", 5, 3, 3, RetryStrategy.FIXED_DELAY, 1000L);

        assertThatThrownBy(() -> queueService.create(100L, request))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void pause_setsPausedTrue() {
        Queue queue = Queue.builder().id(5L).name("q").project(project).paused(false).build();

        when(currentUserService.getCurrentUser()).thenReturn(owner);
        when(projectRepository.findByIdAndOwnerId(100L, 1L)).thenReturn(Optional.of(project));
        when(queueRepository.findByIdAndProjectId(5L, 100L)).thenReturn(Optional.of(queue));
        when(queueRepository.save(any(Queue.class))).thenAnswer(inv -> inv.getArgument(0));

        QueueResponse response = queueService.pause(100L, 5L);

        assertThat(response.paused()).isTrue();
    }
}
