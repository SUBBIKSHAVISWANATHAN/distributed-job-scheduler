package com.jobscheduler.service;

import com.jobscheduler.dto.ProjectDtos.ProjectRequest;
import com.jobscheduler.dto.ProjectDtos.ProjectResponse;
import com.jobscheduler.entity.Project;
import com.jobscheduler.entity.User;
import com.jobscheduler.exception.ResourceNotFoundException;
import com.jobscheduler.repository.ProjectRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final CurrentUserService currentUserService;

    public ProjectResponse create(ProjectRequest request) {
        User owner = currentUserService.getCurrentUser();
        Project project = Project.builder()
                .name(request.name())
                .description(request.description())
                .owner(owner)
                .build();
        projectRepository.save(project);
        return toResponse(project);
    }

    @Transactional(readOnly = true)
    public Page<ProjectResponse> list(Pageable pageable) {
        User owner = currentUserService.getCurrentUser();
        return projectRepository.findByOwnerId(owner.getId(), pageable).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public ProjectResponse get(Long id) {
        Project project = getOwnedProject(id);
        return toResponse(project);
    }

    public ProjectResponse update(Long id, ProjectRequest request) {
        Project project = getOwnedProject(id);
        project.setName(request.name());
        project.setDescription(request.description());
        projectRepository.save(project);
        return toResponse(project);
    }

    public void delete(Long id) {
        Project project = getOwnedProject(id);
        projectRepository.delete(project);
    }

    private Project getOwnedProject(Long id) {
        User owner = currentUserService.getCurrentUser();
        return projectRepository.findByIdAndOwnerId(id, owner.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Project not found: " + id));
    }

    private ProjectResponse toResponse(Project project) {
        return new ProjectResponse(
                project.getId(),
                project.getName(),
                project.getDescription(),
                project.getCreatedAt(),
                project.getUpdatedAt(),
                project.getQueues() == null ? 0 : project.getQueues().size()
        );
    }
}
