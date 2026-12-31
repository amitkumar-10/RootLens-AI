package com.rootlens.backend.mcpclient.callback;

import lombok.extern.slf4j.Slf4j;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Slf4j
public class LoggingToolCallback implements ToolCallback {

    private final ToolCallback delegate;
    private final UUID incidentId;

    public LoggingToolCallback(
            ToolCallback delegate,
            UUID incidentId) {

        this.delegate = delegate;
        this.incidentId = incidentId;
    }

    @Override
    public ToolDefinition getToolDefinition() {

        return delegate.getToolDefinition();
    }

    @Override
    public ToolMetadata getToolMetadata() {

        return delegate.getToolMetadata();
    }

    @Override
    public String call(String toolInput) {

        return call(toolInput, null);
    }

    @Override
    public String call(
            String toolInput,
            ToolContext toolContext) {

        String toolName = getToolDefinition().name();

        long start = System.nanoTime();

        log.info(
                "AI TOOL CALL | Incident: {} | Tool: {}",
                incidentId,
                toolName
        );

        try {

            if (toolContext == null) {

                throw new IllegalStateException(
                        "Investigation tool context is required"
                );
            }

            String result = delegate.call(
                    toolInput,
                    toolContext
            );

            long duration = TimeUnit.NANOSECONDS.toMillis(
                    System.nanoTime() - start
            );

            log.info(
                    "AI TOOL RETURNED | Tool: {} | Duration: {} ms",
                    toolName,
                    duration
            );

            return result;

        } catch (RuntimeException ex) {

            log.warn(
                    "AI TOOL FAILED | Tool: {} | Error: {}",
                    toolName,
                    ex.getClass().getSimpleName()
            );

            throw ex;
        }
    }
}