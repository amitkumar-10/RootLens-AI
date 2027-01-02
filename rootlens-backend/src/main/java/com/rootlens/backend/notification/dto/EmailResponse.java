package com.rootlens.backend.notification.dto;

import java.time.Instant;

public record EmailResponse(boolean success, String message, String messageId, Instant acceptedAt) {}
