package com.rootlens.mcpserver.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.net.http.HttpTimeoutException;

@Component
public final class BackendApiClient {
    public enum Operation {
        RECENT_COMMITS("github/commits"),
        COMMIT_DETAILS("github/commits/%s"),
        CHANGED_FILES("github/commits/%s/files"),
        RECENT_BUILDS("jenkins/builds"),
        BUILD_DETAILS("jenkins/builds/%s"),
        BUILD_LOGS("jenkins/builds/%s/logs"),
        CPU("prometheus/metrics/CPU_USAGE"),
        MEMORY("prometheus/metrics/MEMORY_USAGE"),
        ERRORS("prometheus/metrics/HTTP_ERROR_RATE"),
        LATENCY("prometheus/metrics/RESPONSE_LATENCY"),
        POOL("prometheus/metrics/DATABASE_CONNECTION_POOL"),
        LOGS("loki/logs"),
        EXCEPTIONS("loki/exceptions"),
        FREQUENCY("loki/error-frequency");

        private final String path;

        Operation(String path) {
            this.path = path;
        }

        private String resolve(String argument) {
            return switch (this) {
                case COMMIT_DETAILS, CHANGED_FILES -> {
                    if (argument == null || !argument.matches("[0-9a-fA-F]{40}")) {
                        throw new Failure("INVALID_SHA", "Provide a full 40-character commit SHA.");
                    }
                    yield path.formatted(argument);
                }
                case BUILD_DETAILS, BUILD_LOGS -> {
                    if (argument == null || !argument.matches("[1-9][0-9]{0,9}")
                            || Long.parseLong(argument) > Integer.MAX_VALUE) {
                        throw new Failure("INVALID_BUILD", "Provide a positive Jenkins build number.");
                    }
                    yield path.formatted(argument);
                }
                default -> path;
            };
        }
    }

    public static final class Failure extends RuntimeException {
        public final String code;

        private Failure(String code, String message) {
            super(message);
            this.code = code;
        }
    }

    private final HttpClient client;
    private final String baseUrl;
    private final String token;
    private final int timeoutSeconds;
    private final int maxBytes;

    public BackendApiClient(
            @Value("${app.backend.base-url}") String url,
            @Value("${app.backend.internal-token}") String token,
            @Value("${app.backend.timeout-seconds:25}") int timeoutSeconds,
            @Value("${app.backend.max-response-bytes:65536}") int maxBytes) {

        URI base = URI.create(url);
        boolean local = "localhost".equalsIgnoreCase(base.getHost())
                || "127.0.0.1".equals(base.getHost()) || "[::1]".equals(base.getHost());
        if (base.getHost() == null || base.getUserInfo() != null || base.getQuery() != null
                || base.getFragment() != null || !("https".equalsIgnoreCase(base.getScheme())
                || (local && "http".equalsIgnoreCase(base.getScheme())))) {
            throw new IllegalStateException("Use HTTPS or local HTTP for the backend.");
        }
        if (token == null || token.isBlank() || token.length() < 32
                || timeoutSeconds < 1 || timeoutSeconds > 120
                || maxBytes < 1024 || maxBytes > 1048576) {
            throw new IllegalStateException("Invalid internal token or backend limits.");
        }
        this.baseUrl = url.replaceAll("/+$", "");
        this.token = token;
        this.timeoutSeconds = timeoutSeconds;
        this.maxBytes = maxBytes;
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(Math.min(5, timeoutSeconds)))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public String fetch(Operation operation, UUID projectId, UUID incidentId,
                        UUID claimId, String argument) {
        String path = operation.resolve(argument);
        URI uri = URI.create(baseUrl + "/internal/v1/investigations/" + incidentId + "/" + path);
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header("Authorization", "Bearer " + token)
                .header("X-Project-Id", projectId.toString())
                .header("X-Claim-Id", claimId.toString())
                .header("Accept", "application/json")
                .GET().build();

        // The future completes only after the bounded subscriber finishes the body.
        var pending = client.sendAsync(request, info -> new LimitedBody(maxBytes));
        try {
            var response = pending.get(timeoutSeconds, TimeUnit.SECONDS);
            if (response.statusCode() != 200) throw statusError(response.statusCode());
            if (response.body() == null) {
                throw new Failure("RESPONSE_TOO_LARGE", "Backend result exceeded the byte limit.");
            }
            String contentType = response.headers().firstValue("Content-Type").orElse("");
            String body = response.body().strip();
            if (!contentType.split(";", 2)[0].trim().equalsIgnoreCase("application/json")
                    || !(body.startsWith("{") || body.startsWith("["))) {
                throw new Failure("INVALID_RESPONSE", "Expected a JSON object or array.");
            }
            return body;
        } catch (TimeoutException ex) {
            pending.cancel(true);
            throw timeout();
        } catch (InterruptedException ex) {
            pending.cancel(true);
            Thread.currentThread().interrupt();
            throw new Failure("INTERRUPTED", "Tool request interrupted.");
        } catch (ExecutionException ex) {
            if (ex.getCause() instanceof HttpTimeoutException) throw timeout();
            throw new Failure("BACKEND_UNAVAILABLE", "Backend request could not be completed.");
        }
    }

    private static Failure timeout() {
        return new Failure("TIMEOUT", "Backend request timed out.");
    }

    private static Failure statusError(int status) {
        return switch (status) {
            case 400, 422 -> new Failure("BAD_REQUEST", "Backend rejected the request.");
            case 401 -> new Failure("UNAUTHORIZED", "Backend authentication failed.");
            case 403 -> new Failure("FORBIDDEN", "Access denied for this investigation or resource.");
            case 404 -> new Failure("NOT_FOUND", "Requested resource was not found.");
            case 409 -> new Failure("CONFLICT", "Integration or investigation is unavailable.");
            case 429 -> new Failure("RATE_LIMITED", "Request rate limit reached.");
            case 408, 504 -> timeout();
            case 502, 503 -> new Failure("UPSTREAM_UNAVAILABLE", "Upstream service unavailable.");
            default -> new Failure("BACKEND_ERROR", "Unexpected backend response.");
        };
    }

    // Stop receiving oversized bodies before copying them into memory.
    private static final class LimitedBody implements HttpResponse.BodySubscriber<String> {
        private final int limit;
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final CompletableFuture<String> body = new CompletableFuture<>();
        private Flow.Subscription subscription;

        LimitedBody(int limit) {
            this.limit = limit;
        }

        @Override public CompletionStage<String> getBody() { return body; }

        @Override public void onSubscribe(Flow.Subscription subscription) {
            this.subscription = subscription;
            subscription.request(1);
        }

        @Override public void onNext(List<ByteBuffer> buffers) {
            for (ByteBuffer buffer : buffers) {
                int count = buffer.remaining();
                if (count > limit - bytes.size()) {
                    body.complete(null);
                    subscription.cancel();
                    return;
                }
                byte[] chunk = new byte[count];
                buffer.get(chunk);
                bytes.writeBytes(chunk);
            }
            subscription.request(1);
        }

        @Override public void onError(Throwable error) {
            body.completeExceptionally(error);
        }

        @Override public void onComplete() {
            body.complete(bytes.toString(StandardCharsets.UTF_8));
        }
    }
}
