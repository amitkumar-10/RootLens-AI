package com.rootlens.backend.project.service;

import com.rootlens.backend.authentication.entity.User;
import com.rootlens.backend.authentication.repository.UserRepository;
import com.rootlens.backend.project.entity.Project;
import com.rootlens.backend.project.enums.ProjectStatus;
import com.rootlens.backend.project.repository.ProjectRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProjectAccessService {

    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;

    // Verify user account
    public User getActiveUser(UUID userId) {

        return userRepository.findById(userId)
                .filter(User::isEnabled)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.UNAUTHORIZED,
                                "User account unavailable"
                        )
                );
    }

    // Verify project ownership
    public Project getOwnedProject(
            UUID projectId,
            UUID userId) {

        getActiveUser(userId);

        return projectRepository
                .findByIdAndOwner_Id(projectId, userId)
                .orElseThrow(() ->
                        new ResponseStatusException(
                                HttpStatus.NOT_FOUND,
                                "Project not found"
                        )
                );
    }

    // Verify project is active
    public Project getActiveProject(
            UUID projectId,
            UUID userId) {

        Project project = getOwnedProject(
                projectId,
                userId
        );

        if (project.getStatus() != ProjectStatus.ACTIVE) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Project is not active"
            );
        }

        return project;
    }

    // Verify project can be modified
    public Project getEditableProject(
            UUID projectId,
            UUID userId) {

        Project project = getOwnedProject(
                projectId,
                userId
        );

        if (project.getStatus() == ProjectStatus.ARCHIVED) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Archived projects cannot be modified"
            );
        }

        return project;
    }
}