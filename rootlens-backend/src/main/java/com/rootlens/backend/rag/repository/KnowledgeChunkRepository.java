package com.rootlens.backend.rag.repository;

import com.rootlens.backend.knowledge.enums.DocumentSourceType;
import com.rootlens.backend.rag.dto.EmbeddedChunk;
import com.rootlens.backend.rag.dto.SemanticSearchResult;

import lombok.RequiredArgsConstructor;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class KnowledgeChunkRepository {

    private final JdbcTemplate jdbcTemplate;

    // 1. Store chunks and embeddings
    public void saveAll(
            UUID projectId,
            UUID documentId,
            List<EmbeddedChunk> chunks) {

        if (chunks == null || chunks.isEmpty()) {

            throw new IllegalArgumentException(
                    "Embedding chunks cannot be empty"
            );
        }

        String sql = """
                INSERT INTO knowledge_chunks (
                    id,
                    project_id,
                    document_id,
                    chunk_index,
                    content,
                    embedding,
                    embedding_model,
                    created_at
                )
                VALUES (
                    ?, ?, ?, ?, ?,
                    CAST(? AS vector),
                    ?, CURRENT_TIMESTAMP
                )
                """;

        jdbcTemplate.batchUpdate(
                sql,
                chunks,
                50,
                (statement, chunk) -> {

                    statement.setObject(1, UUID.randomUUID());
                    statement.setObject(2, projectId);
                    statement.setObject(3, documentId);
                    statement.setInt(4, chunk.chunkIndex());
                    statement.setString(5, chunk.content());

                    statement.setString(
                            6,
                            toVectorString(chunk.embedding())
                    );

                    statement.setString(
                            7,
                            chunk.embeddingModel()
                    );
                }
        );
    }

    // 2. Delete document chunks
    public int deleteByDocumentId(
            UUID projectId,
            UUID documentId) {

        String sql = """
                DELETE FROM knowledge_chunks
                WHERE project_id = ?
                AND document_id = ?
                """;

        return jdbcTemplate.update(
                sql,
                projectId,
                documentId
        );
    }

    // 3. Count document chunks
    public long countByDocumentId(
            UUID projectId,
            UUID documentId) {

        String sql = """
                SELECT COUNT(*)
                FROM knowledge_chunks
                WHERE project_id = ?
                AND document_id = ?
                """;

        Long count = jdbcTemplate.queryForObject(
                sql,
                Long.class,
                projectId,
                documentId
        );

        return count == null ? 0 : count;
    }

    // 4. Semantic similarity search
    public List<SemanticSearchResult> searchSimilarChunks(
            UUID projectId,
            float[] queryEmbedding,
            String embeddingModel,
            int topK,
            double minimumSimilarity) {

        String sql = """
                SELECT
                    c.id AS chunk_id,
                    c.document_id,
                    d.title AS document_title,
                    d.source_type,
                    d.source_name,
                    c.chunk_index,
                    c.content,

                    1 - (
                        c.embedding <=> CAST(? AS vector)
                    ) AS similarity_score

                FROM knowledge_chunks c

                INNER JOIN knowledge_documents d
                    ON c.document_id = d.id
                    AND c.project_id = d.project_id

                WHERE c.project_id = ?

                AND d.status = 'COMPLETED'

                AND c.embedding_model = ?

                AND (
                    c.embedding <=> CAST(? AS vector)
                ) <= 1 - ?

                ORDER BY
                    c.embedding <=> CAST(? AS vector) ASC

                LIMIT ?
                """;

        String vector = toVectorString(queryEmbedding);

        return jdbcTemplate.query(
                sql,
                searchResultMapper(),
                vector,
                projectId,
                embeddingModel,
                vector,
                minimumSimilarity,
                vector,
                topK
        );
    }

    // 5. Historical incident similarity search
    public List<SemanticSearchResult> searchHistoricalIncidents(
            UUID projectId,
            float[] queryEmbedding,
            String embeddingModel,
            int topK,
            double minimumSimilarity) {

        String sql = """
                WITH ranked_chunks AS (

                    SELECT
                        c.id AS chunk_id,
                        c.document_id,
                        d.title AS document_title,
                        d.source_type,
                        d.source_name,
                        c.chunk_index,
                        c.content,

                        1 - (
                            c.embedding <=> CAST(? AS vector)
                        ) AS similarity_score,

                        ROW_NUMBER() OVER (
                            PARTITION BY c.document_id

                            ORDER BY
                                c.embedding <=> CAST(? AS vector),
                                c.chunk_index
                        ) AS chunk_rank

                    FROM knowledge_chunks c

                    INNER JOIN knowledge_documents d
                        ON c.document_id = d.id
                        AND c.project_id = d.project_id

                    WHERE c.project_id = ?

                    AND d.status = 'COMPLETED'

                    AND d.source_type = 'INCIDENT_RESOLUTION'

                    AND c.embedding_model = ?
                )

                SELECT *
                FROM ranked_chunks

                WHERE chunk_rank = 1

                AND similarity_score >= ?

                ORDER BY similarity_score DESC, document_id

                LIMIT ?
                """;

        String vector = toVectorString(queryEmbedding);

        return jdbcTemplate.query(
                sql,
                searchResultMapper(),
                vector,
                vector,
                projectId,
                embeddingModel,
                minimumSimilarity,
                topK
        );
    }

    // 6. Common result mapping
    private RowMapper<SemanticSearchResult> searchResultMapper() {

        return (rs, rowNum) -> new SemanticSearchResult(

                rs.getObject("chunk_id", UUID.class),

                rs.getObject("document_id", UUID.class),

                rs.getString("document_title"),

                DocumentSourceType.valueOf(
                        rs.getString("source_type")
                ),

                rs.getString("source_name"),

                rs.getInt("chunk_index"),

                rs.getString("content"),

                rs.getDouble("similarity_score")
        );
    }

    // 7. Convert Java float array into pgvector format
    private String toVectorString(float[] embedding) {

        if (embedding == null || embedding.length != 768) {

            throw new IllegalArgumentException(
                    "Embedding must contain 768 dimensions"
            );
        }

        for (float value : embedding) {

            if (!Float.isFinite(value)) {

                throw new IllegalArgumentException(
                        "Invalid embedding value"
                );
            }
        }

        return Arrays.toString(embedding);
    }
}