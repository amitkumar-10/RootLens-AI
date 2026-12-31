package com.rootlens.backend.agent.service;

import com.rootlens.backend.investigation.queue.InvestigationJob;
import com.rootlens.backend.investigation.service.InvestigationAccessService;
import com.rootlens.backend.knowledge.enums.DocumentSourceType;
import com.rootlens.backend.rag.dto.SemanticSearchResult;
import com.rootlens.backend.rag.repository.KnowledgeChunkRepository;
import com.rootlens.backend.rag.service.EmbeddingService;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class InvestigationKnowledgeService {

    private final InvestigationAccessService access;
    private final EmbeddingService embeddings;
    private final KnowledgeChunkRepository chunks;

    private final double minimumSimilarity;

    public InvestigationKnowledgeService(

            InvestigationAccessService access,

            EmbeddingService embeddings,

            KnowledgeChunkRepository chunks,

            @Value("${app.rag.search.minimum-similarity:0.60}")
            double minimumSimilarity) {

        if (!Double.isFinite(minimumSimilarity)
                || minimumSimilarity < -1
                || minimumSimilarity > 1) {

            throw new IllegalArgumentException(
                    "Invalid minimum similarity threshold"
            );
        }

        this.access = access;
        this.embeddings = embeddings;
        this.chunks = chunks;
        this.minimumSimilarity = minimumSimilarity;
    }

    // Retrieved knowledge reference
    record Reference(

            UUID documentId,

            int chunk,

            DocumentSourceType type,

            String text

    ) {

        String citation() {

            return type + " document "
                    + documentId
                    + ", chunk "
                    + chunk;
        }
    }

    // Retrieve relevant documents and historical incidents
    List<Reference> retrieve(

            InvestigationJob job,

            String topic,

            String facts,

            List<String> notes) {

        // Validate active investigation
        check(job);

        // Prepare semantic search query
        String query = switch (topic) {

            case "DATABASE" ->
                    "Database connection pool saturation, "
                            + "HikariCP timeouts and pending requests";

            case "CPU" ->
                    "High CPU utilization and processing bottlenecks";

            case "MEMORY" ->
                    "High JVM heap memory usage and garbage collection";

            case "LATENCY" ->
                    "Slow HTTP response latency and request timeouts";

            default ->
                    "HTTP error rates and application exceptions";
        };

        List<Reference> refs = new ArrayList<>();

        try {

            // Generate query embedding
            float[] vector = embeddings.embedQuery(

                    query + "\n"
                            + facts.substring(
                            0,
                            Math.min(1000, facts.length())
                    )
            );

            String model = embeddings.getModel();

            // Retrieve relevant technical documentation
            chunks.searchSimilarChunks(

                            job.projectId(),

                            vector,

                            model,

                            10,

                            minimumSimilarity
                    )

                    .stream()

                    .filter(result ->
                            result.sourceType()
                                    != DocumentSourceType
                                    .INCIDENT_RESOLUTION
                    )

                    .limit(3)

                    .map(InvestigationKnowledgeService::reference)

                    .forEach(refs::add);

            // Retrieve similar historical incident resolutions
            chunks.searchHistoricalIncidents(

                            job.projectId(),

                            vector,

                            model,

                            3,

                            minimumSimilarity
                    )

                    .stream()

                    // Exclude the current incident
                    .filter(result ->
                            !("incident:" + job.incidentId())
                                    .equals(result.sourceName())
                    )

                    .limit(2)

                    .map(InvestigationKnowledgeService::reference)

                    .forEach(refs::add);

        } catch (RuntimeException ex) {

            // Continue investigation if RAG is unavailable
            notes.add(
                    "Knowledge retrieval incomplete. "
                            + "Check embedding access and the project index."
            );
        }

        // Revalidate investigation ownership
        check(job);

        return List.copyOf(refs);
    }

    // Validate investigation access and claim ownership
    private void check(InvestigationJob job) {

        access.validateInvestigationAccess(

                job.projectId(),

                job.incidentId(),

                job.claimId()
        );
    }

    // Convert semantic search result into knowledge reference
    private static Reference reference(
            SemanticSearchResult result) {

        String text = result.content()
                .replaceAll("\\s+", " ")
                .strip();

        return new Reference(

                result.documentId(),

                result.chunkIndex(),

                result.sourceType(),

                text.substring(
                        0,
                        Math.min(text.length(), 1000)
                )
        );
    }

    // Prepare retrieved knowledge for Gemini
    static String candidates(List<Reference> refs) {

        StringBuilder prompt = new StringBuilder();

        for (int i = 0; i < refs.size(); i++) {

            Reference ref = refs.get(i);

            prompt.append("\nCandidate ")
                    .append(i + 1)
                    .append(" (")
                    .append(ref.type())
                    .append(") ")
                    .append(ref.text());
        }

        return prompt.toString();
    }
}