package com.rootlens.backend.project.service;

import com.rootlens.backend.authentication.entity.User;
import com.rootlens.backend.project.dto.ProjectRequest;
import com.rootlens.backend.project.dto.ProjectResponse;
import com.rootlens.backend.project.dto.ProjectStatusRequest;
import com.rootlens.backend.project.entity.Project;
import com.rootlens.backend.project.enums.ProjectStatus;
import com.rootlens.backend.project.repository.ProjectRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final ProjectAccessService projectAccessService;

    // 1. Create project
    @Transactional
    public ProjectResponse createProject(
            ProjectRequest request,
            UUID userId) {

        User owner = projectAccessService.getActiveUser(userId);

        String name = normalizeName(request.name());

        // Check duplicate project
        if (projectRepository
                .existsByOwner_IdAndNameAndEnvironment(
                        userId,
                        name,
                        request.environment()
                )) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Project already exists in this environment"
            );
        }

        Project project = new Project(
                name,
                request.description(),
                request.applicationUrl(),
                request.environment(),
                owner
        );

        Project savedProject =
                projectRepository.saveAndFlush(project);

        return mapToResponse(savedProject);
    }

    // 2. Get all projects with optional status filter
    @Transactional(readOnly = true)
    public List<ProjectResponse> getAllProjects(
            UUID userId,
            ProjectStatus status) {

        projectAccessService.getActiveUser(userId);

        List<Project> projects;

        if (status != null) {

            projects = projectRepository
                    .findAllByOwner_IdAndStatusOrderByCreatedAtDesc(
                            userId,
                            status
                    );

        } else {

            projects = projectRepository
                    .findAllByOwner_IdOrderByCreatedAtDesc(
                            userId
                    );
        }

        return projects.stream()
                .map(this::mapToResponse)
                .toList();
    }

    // 3. Get project by ID
    @Transactional(readOnly = true)
    public ProjectResponse getProjectById(
            UUID projectId,
            UUID userId) {

        Project project =
                projectAccessService.getOwnedProject(
                        projectId,
                        userId
                );

        return mapToResponse(project);
    }

    // 4. Update project details
    @Transactional
    public ProjectResponse updateProject(
            UUID projectId,
            UUID userId,
            ProjectRequest request) {

        Project project =
                projectAccessService.getEditableProject(
                        projectId,
                        userId
                );

        String name = normalizeName(request.name());

        // Check duplicate project excluding current project
        if (projectRepository
                .existsByOwner_IdAndNameAndEnvironmentAndIdNot(
                        userId,
                        name,
                        request.environment(),
                        projectId
                )) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Project already exists in this environment"
            );
        }

        project.updateProject(
                name,
                request.description(),
                request.applicationUrl(),
                request.environment()
        );

        Project updatedProject =
                projectRepository.saveAndFlush(project);

        return mapToResponse(updatedProject);
    }

    // 5. Update project status
    @Transactional
    public ProjectResponse updateProjectStatus(
            UUID projectId,
            UUID userId,
            ProjectStatusRequest request) {

        Project project =
                projectAccessService.getOwnedProject(
                        projectId,
                        userId
                );

        switch (request.status()) {

            case ACTIVE -> project.activate();

            case INACTIVE -> project.deactivate();

            case ARCHIVED -> project.archive();
        }

        Project updatedProject =
                projectRepository.saveAndFlush(project);

        return mapToResponse(updatedProject);
    }

    // 6. Archive project
    @Transactional
    public void archiveProject(
            UUID projectId,
            UUID userId) {

        Project project =
                projectAccessService.getOwnedProject(
                        projectId,
                        userId
                );

        project.archive();

        projectRepository.save(project);
    }

    // 7. Normalize and validate project name
    private String normalizeName(String name) {

        String normalizedName = name.strip();

        if (normalizedName.length() < 2) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Project name must contain at least 2 characters"
            );
        }

        return normalizedName;
    }

    // 8. Convert entity to response DTO
    private ProjectResponse mapToResponse(Project project) {

        return new ProjectResponse(
                project.getId(),
                project.getName(),
                project.getDescription(),
                project.getApplicationUrl(),
                project.getEnvironment(),
                project.getStatus(),
                project.getOwner().getId(),
                project.getCreatedAt(),
                project.getUpdatedAt()
        );
    }
}