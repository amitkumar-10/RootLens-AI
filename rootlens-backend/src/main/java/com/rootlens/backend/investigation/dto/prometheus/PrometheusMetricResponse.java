package com.rootlens.backend.investigation.dto.prometheus;

import java.time.Instant;
import java.util.List;

public record PrometheusMetricResponse(

        String metric,
        String unit,
        Instant evaluatedAt,
        List<MetricValue> values,
        boolean dataAvailable,
        boolean truncated

) {

    public record MetricValue(
            String metricName,
            String instance,
            String pool,
            double value
    ) {
    }
}