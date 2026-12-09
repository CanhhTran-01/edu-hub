package com.eduhub.aiassistant.application.port;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

public interface KnowledgeChunkPort {
    void storeChunks(Long sourceId, String processingToken, List<ChunkContent> chunks);

    boolean hasComparableSources();

    List<float[]> embedDocumentChunks(List<ChunkContent> chunks);

    void forEachComparableSource(Consumer<IndexedSource> compareSource);

    List<RetrievedChunk> findRelevantChunks(String question, LocalDate onDate);

    Set<Long> lockAvailableChunkIds(List<Long> chunkIds, LocalDate onDate);

    void deleteUnpublishedChunks(Long sourceId);

    void removeSourceVectors(Long sourceId);

    long countChunks(Long sourceId);

    boolean hasCompleteIndex(Long sourceId);

    record ChunkContent(String content, Integer pageNumber, int tokenCount) {}

    record IndexedSource(
            Long id,
            String title,
            String originalFilename,
            LocalDate effectiveDate,
            boolean canReplace,
            List<IndexedChunk> chunks) {}

    record IndexedChunk(String content, float[] embedding) {}

    record RetrievedChunk(
            Long chunkId,
            Long sourceId,
            String sourceTitle,
            Integer pageNumber,
            String content,
            int tokenCount,
            double relevanceScore,
            LocalDate effectiveDate) {}
}
