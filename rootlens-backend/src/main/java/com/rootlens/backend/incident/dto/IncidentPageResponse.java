package com.rootlens.backend.incident.dto;

import java.util.List;

public record IncidentPageResponse(

        List<IncidentResponse> incidents,

        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean last

) {
}