package com.rootlens.mcpserver.tools.loki;

import com.rootlens.mcpserver.client.BackendApiClient.Operation;
import com.rootlens.mcpserver.client.ToolExecutor;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import org.springframework.ai.mcp.annotation.McpMeta;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.stereotype.Component;

@Component
public class LokiTools {
    private final ToolExecutor executor;

    public LokiTools(ToolExecutor executor) {
        this.executor = executor;
    }

    @McpTool(name = "getApplicationLogs",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = true),
            description = """
                Retrieve up to 50 recent application log
                summaries from Loki during the ten minutes
                preceding the incident.

                Includes timestamps, inferred severity,
                recognized Java exception names and
                predefined diagnostic summaries.

                Use this tool to understand application
                behavior around a production incident.

                Results are summarized and may be incomplete.
                """)
    public CallToolResult getApplicationLogs(McpMeta meta) {
        return executor.run(meta, Operation.LOGS);
    }

    @McpTool(name = "getExceptionLogs",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = true),
            description = """
                Retrieve summarized exception and error
                log entries from Loki during the ten
                minutes preceding the incident.

                Identify recognized Java exceptions,
                database failures, memory exhaustion,
                connection failures and timeout indicators.

                Correlate findings with Prometheus metrics,
                GitHub commits and Jenkins builds.

                Do not assume every matching log entry
                represents a separate failure.
                """)
    public CallToolResult getExceptionLogs(McpMeta meta) {
        return executor.run(meta, Operation.EXCEPTIONS);
    }

    @McpTool(name = "getErrorFrequency",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = true),
            description = """
                Count application log entries containing
                error, exception or fatal indicators in
                the ten minutes preceding the incident.

                Use this tool to estimate error frequency.

                This is a count of matching log entries,
                not a count of unique incidents.

                When dataAvailable is false, do not
                interpret the result as zero errors.
                """)
    public CallToolResult getErrorFrequency(McpMeta meta) {
        return executor.run(meta, Operation.FREQUENCY);
    }
}
