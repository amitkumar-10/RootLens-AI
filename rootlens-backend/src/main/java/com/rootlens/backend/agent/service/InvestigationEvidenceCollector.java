package com.rootlens.backend.agent.service;

import com.rootlens.backend.agent.dto.InvestigationEvidence;
import com.rootlens.backend.agent.enums.EvidenceSource;
import com.rootlens.backend.investigation.queue.InvestigationJob;
import com.rootlens.backend.investigation.service.InvestigationAccessService;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.*;

@Service
public class InvestigationEvidenceCollector {
    private static final System.Logger LOG = System.getLogger(InvestigationEvidenceCollector.class.getName());
    private static final Map<String,String> METRICS = Map.of(
            "getCpuUsage", "CPU_USAGE", "getMemoryUsage", "MEMORY_USAGE",
            "getHttpErrorRate", "HTTP_ERROR_RATE", "getResponseLatency", "RESPONSE_LATENCY",
            "getDatabaseConnectionPoolMetrics", "DATABASE_CONNECTION_POOL");
    static final Set<String> NAMES = Set.of("getCpuUsage", "getMemoryUsage", "getHttpErrorRate",
            "getResponseLatency", "getDatabaseConnectionPoolMetrics", "getExceptionLogs",
            "getApplicationLogs", "getErrorFrequency", "getRecentCommits", "getRecentBuilds");
    private static final Set<String> ERRORS = Set.of("INVALID_CONTEXT", "UNAUTHORIZED", "FORBIDDEN",
            "NOT_FOUND", "CONFLICT", "RATE_LIMITED", "TIMEOUT", "BACKEND_UNAVAILABLE",
            "UPSTREAM_UNAVAILABLE", "RESPONSE_TOO_LARGE", "INVALID_RESPONSE", "INTERNAL_ERROR");
    private final McpSyncClient client;
    private final JsonMapper mapper;
    private final InvestigationAccessService access;

    public InvestigationEvidenceCollector(List<McpSyncClient> clients, JsonMapper mapper,
                                          InvestigationAccessService access) {
        if (clients.size() != 1) throw new IllegalStateException("Expected one RootLens MCP client");
        this.client = clients.get(0);
        this.mapper = mapper;
        this.access = access;
    }

    record Result(String name, String status, InvestigationEvidence evidence,
                  boolean saturatedPool, boolean poolWarning) {
        Result(String name, String status, InvestigationEvidence evidence) {
            this(name, status, evidence, false, false);
        }
    }

    Result read(InvestigationJob job, Map<String,Object> metadata, String name, Instant at) {
        if (!NAMES.contains(name)) throw new IllegalArgumentException("Unsupported investigation tool");
        access.validateInvestigationAccess(job.projectId(), job.incidentId(), job.claimId());
        LOG.log(System.Logger.Level.INFO, "MCP CALL incident={0} tool={1}", job.incidentId(), name);
        Result result;
        try {
            var reply = client.callTool(McpSchema.CallToolRequest.builder(name)
                    .arguments(Map.of()).meta(metadata).build());
            result = decode(name, reply, at);
        } catch (RuntimeException ex) {
            result = new Result(name, "CALL_FAILED", null);
        }
        LOG.log(System.Logger.Level.INFO, "MCP RESULT incident={0} tool={1} status={2}",
                job.incidentId(), name, result.status());
        return result;
    }

    private Result decode(String name, McpSchema.CallToolResult reply, Instant at) {
        if (reply == null || reply.content() == null || reply.content().size() != 1
                || !(reply.content().get(0) instanceof McpSchema.TextContent text)
                || text.text() == null) return new Result(name, "INVALID_RESPONSE", null);
        if (Boolean.TRUE.equals(reply.isError())) {
            String code = text.text().split(":", 2)[0];
            return new Result(name, ERRORS.contains(code) ? code : "TOOL_ERROR", null);
        }
        try {
            JsonNode data = mapper.readTree(text.text());
            InvestigationEvidence evidence = extract(name, data, at);
            if (evidence == null) return new Result(name, "NO_DATA", null);
            return new Result(name, "OK", evidence,
                    name.equals("getDatabaseConnectionPoolMetrics") && saturated(data),
                    name.equals("getExceptionLogs") && poolWarning(data));
        } catch (RuntimeException invalid) {
            return new Result(name, "INVALID_RESPONSE", null);
        }
    }

    private InvestigationEvidence extract(String name, JsonNode data, Instant at) {
        if (METRICS.containsKey(name)) {
            require(METRICS.get(name).equals(data.path("metric").asString("")));
            checkTime(data, "evaluatedAt", at);
            require(data.path("dataAvailable").isBoolean() && data.path("values").isArray());
            if (!data.path("dataAvailable").asBoolean() || data.path("values").isEmpty()) return null;
            String unit = switch (name) {
                case "getMemoryUsage" -> "MiB";
                case "getResponseLatency" -> "milliseconds";
                case "getDatabaseConnectionPoolMetrics" -> "connections";
                default -> "percent";
            };
            require(unit.equals(data.path("unit").asString("")));
            String label = switch (name) {
                case "getCpuUsage" -> "Peak process CPU over 5 min";
                case "getMemoryUsage" -> "Heap used";
                case "getHttpErrorRate" -> "5xx request rate over 5 min";
                case "getResponseLatency" -> "Mean HTTP latency over 5 min";
                default -> "Pool samples";
            };
            List<String> values = new ArrayList<>();
            Map<List<String>, Integer> groups = new HashMap<>();
            for (JsonNode row : data.path("values")) {
                if (values.size() >= 12) break;
                require(row.path("value").isNumber());
                double v = row.path("value").asDouble();
                require(Double.isFinite(v) && v >= 0 && (!unit.equals("percent") || v <= 100));
                String key = "";
                if (unit.equals("connections")) {
                    String metric = row.path("metricName").asString("");
                    require(metric.matches("hikaricp_connections_(active|idle|pending|max|min)"));
                    String instance = row.path("instance").asString("");
                    String pool = row.path("pool").asString("");
                    require(!instance.isBlank() && !pool.isBlank());
                    int group = groups.computeIfAbsent(List.of(instance, pool), k -> groups.size()+1);
                    key = "group" + group + " " + metric.substring("hikaricp_connections_".length()) + "=";
                }
                values.add(key + v);
            }
            boolean limited = data.path("truncated").asBoolean(false)
                    || data.path("values").size() > values.size();
            return new InvestigationEvidence(EvidenceSource.PROMETHEUS, name,
                    label + " at " + at + " (" + unit + "): " + String.join(", ", values)
                            + (limited ? " (partial)" : ""),
                    "A measurement at the alert window cannot establish a trend or cause.");
        }
        if (name.equals("getRecentCommits") || name.equals("getRecentBuilds")) {
            require(data.isArray());
            if (data.isEmpty()) return null;
            boolean git = name.equals("getRecentCommits");
            int count = 0;
            for (JsonNode row : data) {
                if (git) require(row.path("sha").asString("").matches("[a-fA-F0-9]{40}"));
                else require(row.path("buildNumber").asInt(-1) > 0);
                Instant time = Instant.parse(row.path(git ? "committedAt" : "startedAt").asString(""));
                if (!time.isAfter(at) && !time.isBefore(at.minusSeconds(3600))) count++;
            }
            if (count == 0) return null;
            return new InvestigationEvidence(git ? EvidenceSource.GITHUB : EvidenceSource.JENKINS,
                    name, count + (git ? " commits" : " build starts") +
                    " in the returned sample during the hour ending " + at,
                    "Timing alone does not confirm a deployment or its effect.");
        }
        checkTime(data, "endTime", at);
        checkTime(data, "startTime", at.minusSeconds(600));
        String observation;
        if (name.equals("getErrorFrequency")) {
            require(data.path("dataAvailable").isBoolean());
            if (!data.path("dataAvailable").asBoolean()) return null;
            require(data.path("errorCount").isIntegralNumber() && data.path("errorCount").asLong() >= 0);
            observation = data.path("errorCount").asLong() + " matching error log entries";
        } else {
            JsonNode logs = data.path("logs");
            require(logs.isArray() && logs.size() == data.path("returnedLogs").asInt(-1));
            if (logs.isEmpty()) return null;
            int pool = 0, timeout = 0, nulls = 0, memory = 0;
            for (JsonNode row : logs) {
                Instant t = Instant.parse(row.path("timestamp").asString(""));
                require(!t.isAfter(at) && !t.isBefore(at.minusSeconds(600)));
                switch (row.path("message").asString("")) {
                    case "Database connection pool unavailable" -> pool++;
                    case "Timeout indicator detected" -> timeout++;
                    case "Null reference encountered" -> nulls++;
                    case "JVM memory exhaustion detected" -> memory++;
                }
            }
            observation = logs.size() + " returned log summaries" +
                    (data.path("truncated").asBoolean(false) ? " (partial)" : "") +
                    "; pool unavailable=" + pool + ", timeout=" + timeout +
                    ", null reference=" + nulls + ", memory exhaustion=" + memory;
        }
        return new InvestigationEvidence(EvidenceSource.LOKI, name,
                observation + " in 10 min ending " + at, "Log entries may describe the same event.");
    }

    // Require active, maximum and pending for one specific pool on one instance.
    private static boolean saturated(JsonNode data) {
        if (data.path("truncated").asBoolean(false) || data.path("values").size() > 12) return false;
        Map<List<String>,Map<String,Double>> pools = new HashMap<>();
        for (JsonNode row : data.path("values")) {
            var id = List.of(row.path("instance").asString(""), row.path("pool").asString(""));
            var gauges = pools.computeIfAbsent(id, ignored -> new HashMap<>());
            if (gauges.put(row.path("metricName").asString(""), row.path("value").asDouble()) != null)
                return false;
        }
        for (var gauges : pools.values()) {
            double max = gauges.getOrDefault("hikaricp_connections_max", 0d);
            double active = gauges.getOrDefault("hikaricp_connections_active", -1d);
            double pending = gauges.getOrDefault("hikaricp_connections_pending", 0d);
            if (max > 0 && active == max && pending > 0) return true;
        }
        return false;
    }

    private static boolean poolWarning(JsonNode data) {
        for (JsonNode row : data.path("logs")) {
            if ("Database connection pool unavailable".equals(row.path("message").asString("")))
                return true;
        }
        return false;
    }

    private static void checkTime(JsonNode data, String key, Instant expected) {
        require(expected.equals(Instant.parse(data.path(key).asString(""))));
    }

    private static void require(boolean ok) {
        if (!ok) throw new IllegalArgumentException("Unexpected evidence format");
    }
}
