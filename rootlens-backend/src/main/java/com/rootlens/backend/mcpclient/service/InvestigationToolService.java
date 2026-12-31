package com.rootlens.backend.mcpclient.service;

import com.rootlens.backend.investigation.queue.InvestigationJob;
import com.rootlens.backend.mcpclient.callback.LoggingToolCallback;

import lombok.RequiredArgsConstructor;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.mcp.SyncMcpToolCallbackProvider;
import org.springframework.ai.tool.ToolCallback;

import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class InvestigationToolService {

    private final SyncMcpToolCallbackProvider investigationToolProvider;

    private final InvestigationContextService investigationContextService;

    // 1. Retrieve available tools
    public ToolCallback[] getTools() {

        ToolCallback[] tools =
                investigationToolProvider.getToolCallbacks();

        if (tools == null || tools.length == 0) {

            throw new IllegalStateException(
                    "No investigation tools available"
            );
        }

        return tools;
    }

    // 2. Retrieve tool names
    public List<String> getToolNames() {

        return Arrays.stream(getTools())
                .map(tool ->
                        tool.getToolDefinition().name()
                )
                .sorted()
                .toList();
    }

    // 3. Attach investigation-specific tools
    public ChatClient.ChatClientRequestSpec attachTools(

            ChatClient.ChatClientRequestSpec request,
            InvestigationJob job) {

        // Validate and create metadata
        Map<String, Object> context =
                investigationContextService.createContext(job);

        // Wrap callbacks for execution logging
        ToolCallback[] trackedTools = Arrays.stream(getTools())
                .map(tool ->
                        new LoggingToolCallback(
                                tool,
                                job.incidentId()
                        )
                )
                .toArray(ToolCallback[]::new);

        // Attach callbacks and protected metadata
        return request
                .tools((Object[]) trackedTools)
                .toolContext(context);
    }
}