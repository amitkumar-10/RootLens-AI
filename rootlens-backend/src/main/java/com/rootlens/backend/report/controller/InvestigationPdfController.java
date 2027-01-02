package com.rootlens.backend.report.controller;

import com.rootlens.backend.report.service.InvestigationPdfService;
import com.rootlens.backend.report.service.InvestigationReportService;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/incidents")
public class InvestigationPdfController {
    private final InvestigationReportService reports;
    private final InvestigationPdfService pdf;

    public InvestigationPdfController(InvestigationReportService reports,
                                      InvestigationPdfService pdf) {
        this.reports = reports;
        this.pdf = pdf;
    }

    @GetMapping(value = "/{incidentId}/report/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    public ResponseEntity<byte[]> download(@PathVariable("projectId") UUID projectId,
                                           @PathVariable("incidentId") UUID incidentId,
                                           @AuthenticationPrincipal Jwt jwt) throws IOException {
        var saved = reports.getReport(projectId, incidentId, UUID.fromString(jwt.getSubject()));
        byte[] body = pdf.render(saved);
        String filename = "RootLens-" + incidentId + ".pdf";
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename).build().toString())
                .cacheControl(CacheControl.noStore())
                .contentLength(body.length)
                .body(body);
    }
}
