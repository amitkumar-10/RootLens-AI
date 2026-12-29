package com.rootlens.backend.webhook.controller;

import com.rootlens.backend.webhook.dto.GrafanaWebhookRequest;
import com.rootlens.backend.webhook.dto.WebhookResponse;
import com.rootlens.backend.webhook.service.WebhookService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/webhooks")
@RequiredArgsConstructor
public class WebhookController {

    private final WebhookService webhookService;

    @PostMapping(
            value = "/alerts/{projectId}",
            consumes = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<WebhookResponse> receiveAlert(
            @PathVariable UUID projectId,
            @Valid @RequestBody GrafanaWebhookRequest request) {

        WebhookResponse response =
                webhookService.processWebhook(
                        projectId,
                        request
                );

        return ResponseEntity.accepted()
                .body(response);
    }
}