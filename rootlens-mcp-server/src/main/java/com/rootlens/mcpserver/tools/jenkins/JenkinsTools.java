package com.rootlens.mcpserver.tools.jenkins;

import com.rootlens.mcpserver.client.BackendApiClient.Operation;
import com.rootlens.mcpserver.client.ToolExecutor;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import org.springframework.ai.mcp.annotation.McpMeta;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

@Component
public class JenkinsTools {
    private final ToolExecutor executor;

    public JenkinsTools(ToolExecutor executor) {
        this.executor = executor;
    }

    @McpTool(name = "getRecentBuilds",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = true),
            description = """
                Retrieve the latest five Jenkins builds
                for the configured project.

                Returns build numbers, results, timestamps,
                durations and build URLs.

                Use this tool to investigate recent build
                failures and their timing relative to
                a production incident.

                A successful build does not necessarily
                indicate a successful deployment.
                """)
    public CallToolResult getRecentBuilds(McpMeta meta) {
        return executor.run(meta, Operation.RECENT_BUILDS);
    }

    @McpTool(name = "getBuildDetails",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = true),
            description = """
                Retrieve detailed information about a recent
                Jenkins build, including build result,
                duration, timestamp and Git commit SHA
                when available.

                Use a build number returned by getRecentBuilds.

                Use this tool to correlate Jenkins builds
                with GitHub commits and production incidents.
                """)
    public CallToolResult getBuildDetails(
            @McpToolParam(description = "Jenkins build number", required = true)
            int buildNumber, McpMeta meta) {
        return executor.run(meta, Operation.BUILD_DETAILS, Integer.toString(buildNumber));
    }

    @McpTool(name = "getBuildLogs",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = true),
            description = """
                Retrieve predefined failure indicators
                extracted from Jenkins console logs.

                Detects recognized compilation errors,
                dependency failures, memory issues,
                deployment failures, authentication errors
                and connectivity problems.

                Only a limited portion of logs is inspected.
                Missing indicators do not prove that the
                build completed successfully.

                Use a build number returned by getRecentBuilds.
                """)
    public CallToolResult getBuildLogs(
            @McpToolParam(description = "Jenkins build number", required = true)
            int buildNumber, McpMeta meta) {
        return executor.run(meta, Operation.BUILD_LOGS, Integer.toString(buildNumber));
    }
}
