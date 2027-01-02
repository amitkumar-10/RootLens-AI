package com.rootlens.backend.notification.service;

import com.rootlens.backend.notification.dto.EmailResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.core.JacksonException;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

@Service
public class BrevoEmailService {
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER).build();
    private final JsonMapper mapper;
    private final boolean enabled;
    private final String key;
    private final String sender;
    private final String name;

    public BrevoEmailService(JsonMapper mapper,
            @Value("${app.email.enabled:false}") boolean enabled,
            @Value("${app.email.brevo.api-key:}") String key,
            @Value("${app.email.sender-email:}") String sender,
            @Value("${app.email.sender-name:RootLens AI}") String name) {
        this.mapper = mapper;
        this.enabled = enabled;
        this.key = key.strip();
        this.sender = sender.strip();
        this.name = name.strip();
    }

    public EmailResponse sendTestEmail(String recipient) {
        return sendEmail(recipient, "RootLens AI email test",
                "<h2>RootLens AI</h2><p>Your backend sent this test through Brevo.</p>");
    }

    // Internal callers must HTML-escape any dynamic content before calling.
    public EmailResponse sendEmail(String recipient, String subject, String htmlContent) {
        if (!enabled || !key.matches("[!-~]+") || !validAddress(sender) || name.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Email is disabled or configuration is incomplete");
        }
        if (!validAddress(recipient) || subject == null || subject.isBlank()
                || subject.length() > 255 || subject.chars().anyMatch(Character::isISOControl)
                || htmlContent == null || htmlContent.isBlank()) {
            throw new IllegalArgumentException("Invalid email fields");
        }
        var payload = Map.of("sender", Map.of("name", name, "email", sender),
                "to", List.of(Map.of("email", recipient)),
                "subject", subject, "htmlContent", htmlContent);
        try {
            var request = HttpRequest.newBuilder(URI.create("https://api.brevo.com/v3/smtp/email"))
                    .timeout(Duration.ofSeconds(15))
                    .header("api-key", key)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload)))
                    .build();
            var response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 201) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Brevo returned HTTP " + response.statusCode());
            }
            String id = mapper.readTree(response.body()).path("messageId").asString("");
            if (id.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Missing Brevo message ID");
            }
            return new EmailResponse(true, "Accepted by Brevo", id, Instant.now());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Email request interrupted");
        } catch (IOException | JacksonException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Unable to confirm Brevo acceptance");
        }
    }

    private static boolean validAddress(String address) {
        return address != null && address.matches("[^@\\s,;<>]+@[^@\\s,;<>]+");
    }
}
