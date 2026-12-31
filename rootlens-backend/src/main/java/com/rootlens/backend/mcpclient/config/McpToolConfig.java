package com.rootlens.backend.mcpclient.config;

import io.modelcontextprotocol.client.McpSyncClient;

import org.springframework.ai.mcp.SyncMcpToolCallbackProvider;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Set;

@Configuration
public class McpToolConfig {

    // Approved investigation tools
    private static final Set<String> ALLOWED_TOOLS = Set.of(

            // GitHub
            "getRecentCommits",
            "getCommitDetails",
            "getChangedFiles",

            // Jenkins
            "getRecentBuilds",
            "getBuildDetails",
            "getBuildLogs",

            // Prometheus
            "getCpuUsage",
            "getMemoryUsage",
            "getHttpErrorRate",
            "getResponseLatency",
            "getDatabaseConnectionPoolMetrics",

            // Loki
            "getApplicationLogs",
            "getExceptionLogs",
            "getErrorFrequency"
    );

    @Bean
    public SyncMcpToolCallbackProvider investigationToolProvider(

            List<McpSyncClient> mcpSyncClients,

            InvestigationMetadataConverter metadataConverter) {

        if (mcpSyncClients.size() != 1) {

            throw new IllegalStateException(
                    "Exactly one RootLens MCP client is required"
            );
        }

        return SyncMcpToolCallbackProvider.builder()

                // Connect existing MCP client
                .mcpClients(mcpSyncClients)

                // Allow approved tools only
                .toolFilter(
                        (connection, tool) ->
                                ALLOWED_TOOLS.contains(tool.name())
                )

                // Preserve original tool names
                .toolNamePrefixGenerator(
                        (connection, tool) -> tool.name()
                )

                // Attach investigation metadata
                .toolContextToMcpMetaConverter(
                        metadataConverter
                ).build();
    }
}