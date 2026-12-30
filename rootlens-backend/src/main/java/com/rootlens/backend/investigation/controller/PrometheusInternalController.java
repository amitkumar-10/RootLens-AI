package com.rootlens.backend.investigation.controller;

import com.rootlens.backend.investigation.dto.prometheus.PrometheusMetricResponse;
import com.rootlens.backend.investigation.enums.PrometheusMetricType;
import com.rootlens.backend.investigation.service.PrometheusInvestigationService;

import lombok.RequiredArgsConstructor;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping(
        "/internal/v1/investigations/{incidentId}/prometheus"
)
@RequiredArgsConstructor
public class PrometheusInternalController {

    private final PrometheusInvestigationService prometheusService;

    @GetMapping("/metrics/{type}")
    public ResponseEntity<PrometheusMetricResponse> getMetrics(

            @PathVariable UUID incidentId,

            @PathVariable PrometheusMetricType type,

            @RequestHeader("X-Project-Id")
            UUID projectId,

            @RequestHeader("X-Claim-Id")
            UUID claimId) {

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(
                        prometheusService.getMetrics(
                                projectId,
                                incidentId,
                                claimId,
                                type
                        )
                );
    }
}