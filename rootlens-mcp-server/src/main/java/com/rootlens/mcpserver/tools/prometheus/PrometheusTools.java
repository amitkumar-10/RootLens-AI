package com.rootlens.mcpserver.tools.prometheus;

import com.rootlens.mcpserver.client.BackendApiClient.Operation;
import com.rootlens.mcpserver.client.ToolExecutor;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import org.springframework.ai.mcp.annotation.McpMeta;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.stereotype.Component;

@Component
public class PrometheusTools {
    private final ToolExecutor executor;

    public PrometheusTools(ToolExecutor executor) {
        this.executor = executor;
    }

    @McpTool(name = "getCpuUsage",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = true),
            description = """
                Retrieve peak application process CPU usage
                as a percentage during the five minutes
                preceding the incident.

                Use this tool to investigate CPU spikes
                and application performance degradation.

                Missing data must not be interpreted as zero.
                """)
    public CallToolResult getCpuUsage(McpMeta meta) {
        return executor.run(meta, Operation.CPU);
    }

    @McpTool(name = "getMemoryUsage",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = true),
            description = """
                Retrieve JVM heap memory usage in MiB
                at the incident start time.

                Use this tool to investigate memory pressure.

                Heap usage alone cannot establish
                a memory leak or memory exhaustion.
                """)
    public CallToolResult getMemoryUsage(McpMeta meta) {
        return executor.run(meta, Operation.MEMORY);
    }

    @McpTool(name = "getHttpErrorRate",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = true),
            description = """
                Retrieve the percentage of HTTP requests
                returning server-side 5xx errors over the
                five minutes preceding the incident.

                Use this tool to determine the impact
                of application failures.
                """)
    public CallToolResult getHttpErrorRate(McpMeta meta) {
        return executor.run(meta, Operation.ERRORS);
    }

    @McpTool(name = "getResponseLatency",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = true),
            description = """
                Retrieve mean HTTP response latency
                in milliseconds over the five minutes
                preceding the incident.

                Use this tool to investigate slow requests
                and application performance degradation.
                """)
    public CallToolResult getResponseLatency(McpMeta meta) {
        return executor.run(meta, Operation.LATENCY);
    }

    @McpTool(name = "getDatabaseConnectionPoolMetrics",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = true),
            description = """
                Retrieve HikariCP database connection pool
                metrics at the incident start time.

                Includes active, idle, pending, maximum
                and minimum connections when available.

                Use this tool to investigate database
                connection pool exhaustion and request delays.

                Compare values for the same instance and pool.
                Missing metrics must not be treated as zero.
                """)
    public CallToolResult getDatabaseConnectionPoolMetrics(McpMeta meta) {
        return executor.run(meta, Operation.POOL);
    }
}
