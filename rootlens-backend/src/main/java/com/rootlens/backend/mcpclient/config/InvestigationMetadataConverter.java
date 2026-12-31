package com.rootlens.backend.mcpclient.config;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.mcp.ToolContextToMcpMetaConverter;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

@Component
public class InvestigationMetadataConverter
        implements ToolContextToMcpMetaConverter {

    @Override
    public Map<String, Object> convert(
            ToolContext toolContext) {

        if (toolContext == null ||
                toolContext.getContext() == null) {

            throw new IllegalArgumentException(
                    "Investigation context is missing"
            );
        }

        Map<String, Object> context =
                toolContext.getContext();

        String projectId = extractUuid(
                context,
                "projectId"
        );

        String incidentId = extractUuid(
                context,
                "incidentId"
        );

        String claimId = extractUuid(
                context,
                "claimId"
        );

        return Map.of(
                "projectId", projectId,
                "incidentId", incidentId,
                "claimId", claimId
        );
    }

    // Validate UUID values
    private String extractUuid(
            Map<String, Object> context,
            String key) {

        Object value = context.get(key);

        if (!(value instanceof String text)
                || text.isBlank()) {

            throw new IllegalArgumentException(
                    "Missing investigation context: " + key
            );
        }

        try {

            UUID uuid = UUID.fromString(text);

            if (!uuid.toString().equalsIgnoreCase(text)) {

                throw new IllegalArgumentException(
                        "Invalid UUID format"
                );
            }

            return uuid.toString();

        } catch (IllegalArgumentException ex) {

            throw new IllegalArgumentException(
                    "Invalid investigation context: " + key
            );
        }
    }
}