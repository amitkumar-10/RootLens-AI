package com.rootlens.backend.mcpclient.config;

import io.modelcontextprotocol.client.McpSyncClient;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;
import java.util.HashSet;

@Slf4j
@Component
@RequiredArgsConstructor
public class McpConnectionVerifier implements ApplicationRunner {

    private final List<McpSyncClient> mcpSyncClients;

    private static final Set<String> EXPECTED_TOOLS = Set.of(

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

    @Override
    public void run(ApplicationArguments args) {

        log.info("Starting MCP connection verification");

        if (mcpSyncClients.isEmpty()) {

            log.warn("No MCP clients configured");
            return;
        }

        for (McpSyncClient client : mcpSyncClients) {

            try {

                var result = client.listTools();

                Set<String> discoveredTools = new HashSet<>();

                log.info("MCP server connected successfully");

                for (var tool : result.tools()) {

                    discoveredTools.add(tool.name());

                    log.info(
                            "Discovered MCP tool: {}",
                            tool.name()
                    );
                }

                log.info(
                        "Total MCP tools discovered: {}",
                        discoveredTools.size()
                );

                Set<String> missingTools =
                        new HashSet<>(EXPECTED_TOOLS);

                missingTools.removeAll(discoveredTools);

                if (missingTools.isEmpty()) {

                    log.info(
                            "All 14 expected RootLens MCP tools discovered"
                    );

                } else {

                    log.warn(
                            "Missing MCP tools: {}",
                            missingTools
                    );
                }

            } catch (RuntimeException ex) {

                log.error(
                        "MCP tool discovery failed: {}",
                        ex.getClass().getSimpleName()
                );
            }
        }
    }
}