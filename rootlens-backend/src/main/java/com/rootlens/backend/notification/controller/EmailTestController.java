package com.rootlens.backend.notification.controller;

import com.rootlens.backend.notification.dto.EmailResponse;
import com.rootlens.backend.notification.service.BrevoEmailService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

@RestController
@ConditionalOnProperty(name = "app.email.test-enabled", havingValue = "true")
public class EmailTestController {
    private final BrevoEmailService email;
    private final JdbcTemplate jdbc;
    private final String recipient;
    private final AtomicBoolean used = new AtomicBoolean();

    public EmailTestController(BrevoEmailService email, JdbcTemplate jdbc,
            @Value("${app.email.test-email:}") String recipient) {
        this.email = email;
        this.jdbc = jdbc;
        this.recipient = recipient.strip();
    }

    @PostMapping("/api/v1/notifications/email/test")
    public EmailResponse test(@AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Login required");
        }
        if (recipient.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Test address missing");
        }
        Boolean allowed = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM users WHERE id = ? AND enabled = true
                               AND lower(email) = lower(?))
                """, Boolean.class, UUID.fromString(jwt.getSubject()), recipient);
        if (!Boolean.TRUE.equals(allowed)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Test account required");
        }
        if (!used.compareAndSet(false, true)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Test already sent or running");
        }
        try {
            return email.sendTestEmail(recipient);
        } catch (RuntimeException failure) {
            used.set(false);
            throw failure;
        }
    }
}
