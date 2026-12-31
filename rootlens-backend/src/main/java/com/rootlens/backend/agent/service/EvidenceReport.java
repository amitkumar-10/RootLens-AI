package com.rootlens.backend.agent.service;

import com.rootlens.backend.agent.dto.AiInvestigationReport;
import com.rootlens.backend.agent.dto.InvestigationEvidence;
import com.rootlens.backend.agent.dto.RecommendedAction;
import com.rootlens.backend.agent.enums.ActionPriority;
import com.rootlens.backend.agent.enums.ConfidenceLevel;
import java.util.*;

final class EvidenceReport {
    private EvidenceReport() {}

    static AiInvestigationReport build(String topic, List<InvestigationEvidenceCollector.Result> results,
                                       String first, List<String> notes) {
        return build(topic, results, first, notes, List.of());
    }

    static AiInvestigationReport build(String topic, List<InvestigationEvidenceCollector.Result> results,
                                       String first, List<String> notes, List<String> citations) {
        List<InvestigationEvidence> evidence = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (var result : results) {
            if (result.evidence() == null) {
                missing.add(result.name() + " - " + result.status());
            } else if (result.name().equals(first)) {
                evidence.add(0, result.evidence());
            } else {
                evidence.add(result.evidence());
            }
        }
        missing.addAll(notes);
        missing.add("No verified causal link between these observations and a specific change.");
        boolean empty = evidence.isEmpty();
        boolean poolPattern = topic.equals("DATABASE")
                && results.stream().anyMatch(InvestigationEvidenceCollector.Result::saturatedPool)
                && results.stream().anyMatch(InvestigationEvidenceCollector.Result::poolWarning);
        String summary = topic + " alert. " + (empty
                ? "No usable tool evidence was collected."
                : evidence.size() + " usable tool results. Review " + evidence.get(0).toolName() + " first.");
        var action = new RecommendedAction(
                empty ? "Check monitoring coverage" : "Review the measured evidence",
                empty ? "Check the failed or empty sources and retention for the alert window."
                        : "Compare " + evidence.get(0).toolName() + " with a healthy baseline for the same service.",
                ActionPriority.MEDIUM, "Determine whether the reported symptom is reproducible.",
                "Read-only review. No change is authorized.");
        var review = new ArrayList<RecommendedAction>();
        review.add(action);
        if (!empty) {
            for (String citation : citations) {
                review.add(new RecommendedAction("Review related knowledge",
                        "Compare " + evidence.get(0).toolName() + " with " + citation + ".",
                        ActionPriority.MEDIUM, "Identify a diagnostic check for this incident.",
                        "Context only. Verify against live observations before acting."));
            }
        }
        return new AiInvestigationReport(summary,
                poolPattern ? "Connection pool saturation may have contributed. The underlying cause is undetermined."
                        : "Undetermined",
                poolPattern ? ConfidenceLevel.MEDIUM : ConfidenceLevel.LOW,
                poolPattern ? "A full pool with pending requests and a pool warning were observed in the alert window." :
                        empty ? "The alert has no corroborating tool data."
                                : "Observations are available, but no underlying cause has been established.",
                List.of(), "User impact is unverified.", List.copyOf(evidence),
                List.copyOf(review), List.of(), List.of(), List.copyOf(missing));
    }
}
