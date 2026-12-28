package com.rootlens.backend.authentication.dto;

import com.rootlens.backend.authentication.enums.Role;

import java.time.Instant;
import java.util.UUID;

public record RegisterResponse(
        UUID id,
        String name,
        String email,
        Role role,
        Instant createdAt
) {}