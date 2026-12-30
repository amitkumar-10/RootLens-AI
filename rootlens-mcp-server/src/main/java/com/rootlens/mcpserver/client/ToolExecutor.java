package com.rootlens.mcpserver.client;

import com.rootlens.mcpserver.client.BackendApiClient.Operation;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import org.springframework.ai.mcp.annotation.McpMeta;
import org.springframework.stereotype.Component;
import java.util.UUID;

@Component
public final class ToolExecutor {
    private static final System.Logger LOG = System.getLogger(ToolExecutor.class.getName());
    private final BackendApiClient backend;

    public ToolExecutor(BackendApiClient backend) {
        this.backend = backend;
    }

    public CallToolResult run(McpMeta meta, Operation operation) {
        return run(meta, operation, null);
    }

    public CallToolResult run(McpMeta meta, Operation operation, String argument) {
        try {
            UUID project = id(meta, "projectId");
            UUID incident = id(meta, "incidentId");
            UUID claim = id(meta, "claimId");
            if (project == null || incident == null || claim == null) {
                return failure(operation, "INVALID_CONTEXT", "Missing or invalid investigation metadata.");
            }
            String body = backend.fetch(operation, project, incident, claim, argument);
            return CallToolResult.builder().isError(false).addTextContent(body).build();
        } catch (BackendApiClient.Failure error) {
            return failure(operation, error.code, error.getMessage());
        } catch (RuntimeException unexpected) {
            return failure(operation, "INTERNAL_ERROR", "Tool execution failed.");
        }
    }

    private static UUID id(McpMeta meta, String key) {
        if (meta == null || !(meta.get(key) instanceof String text) || text.length() != 36) {
            return null;
        }
        try {
            UUID value = UUID.fromString(text);
            return value.toString().equalsIgnoreCase(text) ? value : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static CallToolResult failure(Operation operation, String code, String message) {
        LOG.log(System.Logger.Level.WARNING, "Tool {0} failed with {1}", operation, code);
        return CallToolResult.builder().isError(true).addTextContent(code + ": " + message).build();
    }
}
