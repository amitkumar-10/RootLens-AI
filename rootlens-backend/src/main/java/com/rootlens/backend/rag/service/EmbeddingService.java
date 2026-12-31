package com.rootlens.backend.rag.service;

import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class EmbeddingService {

    private final RestClient restClient;
    private final String model;
    private final int dimensions;

    public EmbeddingService(
            @Qualifier("embeddingRestClient")
            RestClient restClient,

            @Value("${app.embedding.model}")
            String model,

            @Value("${app.embedding.dimensions}")
            int dimensions) {

        this.restClient = restClient;
        this.model = model;
        this.dimensions = dimensions;

        if (dimensions != 768) {
            throw new IllegalStateException(
                    "Embedding dimensions must match vector(768)"
            );
        }
    }

    // Generate embedding for a knowledge document
    public float[] embedDocument(
            String title,
            String content) {

        validateText(content);

        String documentTitle =
                title == null || title.isBlank()
                        ? "none"
                        : title.trim();

        String input = "title: " + documentTitle
                + " | text: " + content.trim();

        return generateEmbedding(input);
    }

    // Generate embedding for an incident search query
    public float[] embedQuery(String query) {

        validateText(query);

        String input =
                "task: search result | query: " + query.trim();

        return generateEmbedding(input);
    }

    // Call Gemini embedding API
    private float[] generateEmbedding(String input) {

        Map<String, Object> request = Map.of(
                "model", "models/" + model,

                "content", Map.of(
                        "parts", List.of(
                                Map.of("text", input)
                        )
                ),

                "outputDimensionality", dimensions
        );

        try {

            EmbeddingResponse response = restClient.post()
                    .uri(
                            "/v1beta/models/{model}:embedContent",
                            model
                    )
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(EmbeddingResponse.class);

            if (response == null
                    || response.embedding() == null
                    || response.embedding().values() == null) {

                throw new IllegalStateException(
                        "Empty embedding response"
                );
            }

            float[] vector = response.embedding().values();

            if (vector.length != dimensions) {

                throw new IllegalStateException(
                        "Unexpected embedding dimensions"
                );
            }

            double magnitude = 0;

            for (float value : vector) {

                if (!Float.isFinite(value)) {
                    throw new IllegalStateException(
                            "Invalid embedding value"
                    );
                }

                magnitude += (double) value * value;
            }

            if (magnitude == 0) {
                throw new IllegalStateException(
                        "Embedding vector cannot be zero"
                );
            }

            log.debug(
                    "Embedding generated with {} dimensions",
                    vector.length
            );

            return vector;

        } catch (RestClientResponseException ex) {

            log.error(
                    "Embedding API failed with HTTP status {}",
                    ex.getStatusCode()
            );

            throw new IllegalStateException(
                    "Embedding provider request failed"
            );

        } catch (RestClientException ex) {

            log.error("Unable to communicate with embedding provider");

            throw new IllegalStateException(
                    "Embedding service unavailable"
            );
        }
    }

    // Validate input
    private void validateText(String text) {

        if (text == null || text.isBlank()) {

            throw new IllegalArgumentException(
                    "Embedding input cannot be empty"
            );
        }
    }

    public String getModel() {
        return model;
    }

    // Gemini response structure
    private record EmbeddingResponse(
            Embedding embedding
    ) {}

    private record Embedding(
            float[] values
    ) {}
}