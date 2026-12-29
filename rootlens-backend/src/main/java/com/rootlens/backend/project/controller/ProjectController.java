package com.rootlens.backend.project.controller;

import com.rootlens.backend.project.dto.ProjectRequest;
import com.rootlens.backend.project.dto.ProjectResponse;
import com.rootlens.backend.project.dto.ProjectStatusRequest;
import com.rootlens.backend.project.enums.ProjectStatus;
import com.rootlens.backend.project.service.ProjectService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects")
@RequiredArgsConstructor
public class ProjectController {

    private final ProjectService projectService;

    // 1. Create project
    @PostMapping
    public ResponseEntity<ProjectResponse> createProject(
            @Valid @RequestBody ProjectRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        ProjectResponse response =
                projectService.createProject(request, userId);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    // 2. Get all projects
    @GetMapping
    public ResponseEntity<List<ProjectResponse>> getAllProjects(
            @RequestParam(required = false) ProjectStatus status,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        List<ProjectResponse> projects =
                projectService.getAllProjects(userId, status);

        return ResponseEntity.ok(projects);
    }

    // 3. Get project by ID
    @GetMapping("/{projectId}")
    public ResponseEntity<ProjectResponse> getProjectById(
            @PathVariable UUID projectId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        ProjectResponse response =
                projectService.getProjectById(projectId, userId);

        return ResponseEntity.ok(response);
    }

    // 4. Update project
    @PutMapping("/{projectId}")
    public ResponseEntity<ProjectResponse> updateProject(
            @PathVariable UUID projectId,
            @Valid @RequestBody ProjectRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        ProjectResponse response =
                projectService.updateProject(
                        projectId,
                        userId,
                        request
                );

        return ResponseEntity.ok(response);
    }

    // 5. Update project status
    @PatchMapping("/{projectId}/status")
    public ResponseEntity<ProjectResponse> updateProjectStatus(
            @PathVariable UUID projectId,
            @Valid @RequestBody ProjectStatusRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        ProjectResponse response =
                projectService.updateProjectStatus(
                        projectId,
                        userId,
                        request
                );

        return ResponseEntity.ok(response);
    }

    // 6. Archive project
    @DeleteMapping("/{projectId}")
    public ResponseEntity<Void> archiveProject(
            @PathVariable UUID projectId,
            @AuthenticationPrincipal Jwt jwt) {

        UUID userId = UUID.fromString(jwt.getSubject());

        projectService.archiveProject(projectId, userId);

        return ResponseEntity.noContent().build();
    }
}