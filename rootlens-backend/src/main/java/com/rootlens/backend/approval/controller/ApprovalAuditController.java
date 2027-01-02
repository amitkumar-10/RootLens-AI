package com.rootlens.backend.approval.controller;

import com.rootlens.backend.approval.dto.ApprovalEvent;
import com.rootlens.backend.approval.service.ApprovalAuditService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/incidents/{incidentId}/approvals")
public class ApprovalAuditController {
    private final ApprovalAuditService service;

    public ApprovalAuditController(ApprovalAuditService service) {
        this.service = service;
    }

    @GetMapping("/history")
    public List<ApprovalEvent> history(@PathVariable("projectId") UUID project,
            @PathVariable("incidentId") UUID incident, @AuthenticationPrincipal Jwt jwt,
            @RequestParam(name="page", defaultValue="0") int page,
            @RequestParam(name="size", defaultValue="20") int size) {
        if (jwt == null || jwt.getSubject() == null)
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Login required");
        UUID user;
        try {
            user = UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid user ID");
        }
        return service.history(project,incident,user,page,size);
    }
}
