package com.rootlens.mcpserver.tools.github;

import com.rootlens.mcpserver.client.BackendApiClient.Operation;
import com.rootlens.mcpserver.client.ToolExecutor;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import org.springframework.ai.mcp.annotation.McpMeta;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

@Component
public class GitHubTools {
    private final ToolExecutor executor;

    public GitHubTools(ToolExecutor executor) {
        this.executor = executor;
    }

    @McpTool(name = "getRecentCommits",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = true),
            description = """
                Retrieve the latest five GitHub commits
                from the configured repository and branch.
                Use this tool to investigate recent code
                changes that may relate to an incident.
                Recent commits alone do not prove causation.
                """)
    public CallToolResult getRecentCommits(McpMeta meta) {
        return executor.run(meta, Operation.RECENT_COMMITS);
    }

    @McpTool(name = "getCommitDetails",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = true),
            description = """
                Retrieve detailed information about a recent
                GitHub commit including its author, timestamp,
                commit message, additions, deletions and files.
                Use a commit SHA returned by getRecentCommits.
                """)
    public CallToolResult getCommitDetails(
            @McpToolParam(description = "Full 40-character GitHub commit SHA", required = true)
            String sha, McpMeta meta) {
        return executor.run(meta, Operation.COMMIT_DETAILS, sha);
    }

    @McpTool(name = "getChangedFiles",
            annotations = @McpTool.McpAnnotations(
                    readOnlyHint = true, destructiveHint = false,
                    idempotentHint = true, openWorldHint = true),
            description = """
                Retrieve up to 30 files changed in a recent
                GitHub commit, including filenames, modification
                status, additions and deletions.
                Use this tool to identify potentially affected
                application components.
                """)
    public CallToolResult getChangedFiles(
            @McpToolParam(description = "Full 40-character GitHub commit SHA", required = true)
            String sha, McpMeta meta) {
        return executor.run(meta, Operation.CHANGED_FILES, sha);
    }
}
