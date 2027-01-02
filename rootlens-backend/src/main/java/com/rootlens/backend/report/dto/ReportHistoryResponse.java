package com.rootlens.backend.report.dto;

import java.util.List;

public record ReportHistoryResponse(

        List<ReportHistoryItem> reports,

        int page,

        int size,

        long totalElements,

        int totalPages,

        boolean last

) {}