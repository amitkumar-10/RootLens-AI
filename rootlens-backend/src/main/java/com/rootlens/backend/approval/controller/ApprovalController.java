package com.rootlens.backend.approval.controller;

import com.rootlens.backend.approval.dto.ActionReview;
import com.rootlens.backend.approval.dto.ReviewDecision;
import com.rootlens.backend.approval.service.ApprovalService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/incidents/{incidentId}/approvals")
public class ApprovalController {
    private final ApprovalService service;

    public ApprovalController(ApprovalService service) {
        this.service = service;
    }

    private UUID user(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null)
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Login required");
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid user ID");
        }
    }

    @GetMapping
    public List<ActionReview> list(@PathVariable("projectId") UUID project,
            @PathVariable("incidentId") UUID incident, @AuthenticationPrincipal Jwt jwt) {
        return service.list(project, incident, user(jwt));
    }

    @PostMapping("/{approvalId}/approve")
    public ActionReview approve(@PathVariable("projectId") UUID project,
            @PathVariable("incidentId") UUID incident, @PathVariable("approvalId") UUID id,
            @RequestBody ReviewDecision input, @AuthenticationPrincipal Jwt jwt) {
        return service.decide(project, incident, id, user(jwt), true, input);
    }

    @PostMapping("/{approvalId}/reject")
    public ActionReview reject(@PathVariable("projectId") UUID project,
            @PathVariable("incidentId") UUID incident, @PathVariable("approvalId") UUID id,
            @RequestBody ReviewDecision input, @AuthenticationPrincipal Jwt jwt) {
        return service.decide(project, incident, id, user(jwt), false, input);
    }
}
