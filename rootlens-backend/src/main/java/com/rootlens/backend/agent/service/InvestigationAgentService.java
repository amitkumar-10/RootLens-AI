package com.rootlens.backend.agent.service;

import com.rootlens.backend.agent.dto.AiInvestigationReport;
import com.rootlens.backend.agent.validation.InvestigationReportValidator;
import com.rootlens.backend.incident.entity.Incident;
import com.rootlens.backend.incident.repository.IncidentRepository;
import com.rootlens.backend.investigation.queue.InvestigationJob;
import com.rootlens.backend.investigation.service.InvestigationAccessService;
import com.rootlens.backend.mcpclient.service.InvestigationContextService;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class InvestigationAgentService {
    private final InvestigationAccessService access;
    private final InvestigationContextService contexts;
    private final IncidentRepository incidents;
    private final InvestigationReportValidator validator;
    private final InvestigationEvidenceCollector collector;
    private final ChatClient analyst;

    public InvestigationAgentService(InvestigationAccessService access,
                                     InvestigationContextService contexts, IncidentRepository incidents,
                                     InvestigationReportValidator validator, InvestigationEvidenceCollector collector,
                                     ChatModel model) {
        this.access = access;
        this.contexts = contexts;
        this.incidents = incidents;
        this.validator = validator;
        this.collector = collector;
        // Separate from the old full-report prompt. No globally registered tools.
        this.analyst = ChatClient.create(model);
    }

    public record Plan(List<String> tools) {}
    public record Ranking(String firstTool) {}

    public AiInvestigationReport investigate(InvestigationJob job) {
        Map<String,Object> metadata = contexts.createContext(job);
        Incident incident = incidents.findByIdAndProject_Id(job.incidentId(), job.projectId())
                .orElseThrow(() -> new IllegalStateException("Incident unavailable"));
        String topic = category(incident);
        var results = new ArrayList<InvestigationEvidenceCollector.Result>();
        var notes = new ArrayList<String>();
        var selected = new LinkedHashSet<String>();
        selected.add(switch (topic) {
            case "CPU" -> "getCpuUsage";
            case "DATABASE" -> "getDatabaseConnectionPoolMetrics";
            case "MEMORY" -> "getMemoryUsage";
            case "LATENCY" -> "getResponseLatency";
            default -> "getHttpErrorRate";
        });
        selected.add("getExceptionLogs");

        // Mandatory reads cannot be skipped by the model.
        for (String name : selected) {
            results.add(collector.read(job, metadata, name, incident.getStartedAt()));
        }

        // No model call if all monitored sources are unavailable.
        if (results.stream().anyMatch(r -> r.evidence() != null)) {
            var available = new TreeSet<>(InvestigationEvidenceCollector.NAMES);
            available.removeAll(selected);
            List<String> extra = List.of();
            try {
                Plan plan = analyst.prompt()
                        .system("Select up to two additional read-only checks from the supplied choices. Return their exact names in tools. Use an empty list if none help.")
                        .messages(new UserMessage("Alert category: " + topic + "\nObservations: "
                                + facts(results) + "\nChoices: " + available))
                        .call().entity(Plan.class);
                if (plan == null || plan.tools() == null) throw new IllegalStateException();
                extra = plan.tools().stream().filter(Objects::nonNull)
                        .filter(available::contains).distinct().limit(2).toList();
            } catch (RuntimeException ex) {
                notes.add("Optional model planning unavailable. Used mandatory checks only.");
            }
            for (String name : extra) {
                results.add(collector.read(job, metadata, name, incident.getStartedAt()));
            }
        }

        var evidence = results.stream().map(InvestigationEvidenceCollector.Result::evidence)
                .filter(Objects::nonNull).toList();
        String first = null;
        if (!evidence.isEmpty()) {
            try {
                Ranking ranking = analyst.prompt()
                        .system("Prioritize one recorded observation for human review. Return its exact tool name in firstTool. No additional claims.")
                        .messages(new UserMessage("Alert category: " + topic + "\n" + facts(results)))
                        .call().entity(Ranking.class);
                if (ranking == null || evidence.stream().noneMatch(e ->
                        e.toolName().equals(ranking.firstTool()))) throw new IllegalStateException();
                first = ranking.firstTool();
            } catch (RuntimeException ex) {
                notes.add("Model prioritization unavailable or invalid. Kept collection order.");
            }
        }
        access.validateInvestigationAccess(job.projectId(), job.incidentId(), job.claimId());
        var report = EvidenceReport.build(topic, results, first, notes);
        validator.validate(report);
        return report;
    }

    private static String facts(List<InvestigationEvidenceCollector.Result> results) {
        StringBuilder text = new StringBuilder();
        for (var result : results) {
            text.append(result.name()).append(": ").append(result.evidence() == null
                    ? result.status() : result.evidence().observation()).append('\n');
        }
        return text.toString();
    }

    private static String category(Incident incident) {
        String title = Objects.toString(incident.getTitle(), "").toLowerCase(Locale.ROOT);
        if (title.contains("cpu")) return "CPU";
        if (title.contains("database") || title.contains("pool") || title.contains("jdbc")) return "DATABASE";
        if (title.contains("memory") || title.contains("heap")) return "MEMORY";
        if (title.contains("latency") || title.contains("slow")) return "LATENCY";
        return "APPLICATION";
    }
}
