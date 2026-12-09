package com.eduhub.aiassistant.application.service;

import com.eduhub.aiassistant.api.dto.response.KnowledgeSourceUploadWarningResponse.SimilarSourceResponse;
import com.eduhub.aiassistant.application.exception.AiAssistantException;
import com.eduhub.aiassistant.application.port.DocumentChunkingPort;
import com.eduhub.aiassistant.application.port.KnowledgeChunkPort;
import com.eduhub.aiassistant.application.port.KnowledgeChunkPort.ChunkContent;
import com.eduhub.aiassistant.application.port.KnowledgeChunkPort.IndexedChunk;
import com.eduhub.aiassistant.domain.policy.AiContentPolicy;
import com.eduhub.aiassistant.domain.policy.KnowledgeDocumentSimilarityPolicy;
import com.eduhub.aiassistant.infrastructure.adapter.KnowledgeDocumentTextExtractor;
import com.eduhub.aiassistant.infrastructure.config.AiRagProperties;
import com.eduhub.shared.exception.ErrorCode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Đối chiếu tệp trong request với chỉ mục hiện có, không ghi nguồn hoặc vector. */
@Service
@RequiredArgsConstructor
public class KnowledgeSourceSimilarityService {
    private final KnowledgeDocumentTextExtractor textExtractor;
    private final DocumentChunkingPort chunkingPort;
    private final KnowledgeChunkPort chunkPort;
    private final AiRagProperties properties;

    public List<SimilarSourceResponse> findSimilarSources(String filename, byte[] fileBytes) {
        if (!chunkPort.hasComparableSources()) return List.of();

        var uploadChunks = readComparableChunks(filename, fileBytes);
        var uploadPhrases = KnowledgeDocumentSimilarityPolicy.extractPhrases(
                uploadChunks.stream().map(ChunkContent::content).toList());
        var uploadEmbeddings = KnowledgeDocumentSimilarityPolicy.normalizeEmbeddings(embedForComparison(uploadChunks));
        double similarityThreshold = properties.getDocumentSimilarityThreshold();
        List<SimilarSourceResponse> similarSources = new ArrayList<>();

        chunkPort.forEachComparableSource(source -> {
            var sourcePhrases = KnowledgeDocumentSimilarityPolicy.extractPhrases(
                    source.chunks().stream().map(IndexedChunk::content).toList());
            double phraseSimilarity =
                    KnowledgeDocumentSimilarityPolicy.scorePhraseSimilarity(uploadPhrases, sourcePhrases);
            // Nếu điểm tối đa vẫn dưới ngưỡng, so từng cặp vector cũng không thể sinh cảnh báo.
            if (!KnowledgeDocumentSimilarityPolicy.meetsThreshold(
                    KnowledgeDocumentSimilarityPolicy.weightedSimilarity(phraseSimilarity, 1), similarityThreshold))
                return;
            double semanticCoverage = KnowledgeDocumentSimilarityPolicy.scoreSemanticCoverage(
                    uploadEmbeddings,
                    source.chunks().stream().map(IndexedChunk::embedding).toList(),
                    properties.getDocumentSemanticMatchThreshold());
            double score = KnowledgeDocumentSimilarityPolicy.weightedSimilarity(phraseSimilarity, semanticCoverage);
            if (KnowledgeDocumentSimilarityPolicy.meetsThreshold(score, similarityThreshold)) {
                similarSources.add(new SimilarSourceResponse(
                        source.id(),
                        source.title(),
                        source.originalFilename(),
                        source.effectiveDate(),
                        score * 100,
                        source.canReplace()));
            }
        });
        return similarSources.stream()
                .sorted(Comparator.comparingDouble(SimilarSourceResponse::similarityPercent)
                        .reversed()
                        .thenComparing(SimilarSourceResponse::id, Comparator.reverseOrder()))
                .toList();
    }

    private List<ChunkContent> readComparableChunks(String filename, byte[] fileBytes) {
        List<ChunkContent> chunks = new ArrayList<>();
        for (var page : textExtractor.extractPages(filename, fileBytes)) {
            if (AiContentPolicy.containsSensitiveDocumentContent(page.content())) {
                throw new AiAssistantException(
                        ErrorCode.INVALID_AI_DOCUMENT,
                        "file",
                        "Phát hiện mẫu định danh cá nhân hoặc thông tin xác thực trong tài liệu.");
            }
            chunks.addAll(chunkingPort.chunk(page.content(), page.pageNumber()));
            if (chunks.size() > properties.getMaximumChunks()) {
                throw new AiAssistantException(
                        ErrorCode.INVALID_AI_DOCUMENT, "file", "Tài liệu vượt giới hạn số đoạn xử lý.");
            }
        }
        if (chunks.isEmpty()) throw new AiAssistantException(ErrorCode.INVALID_AI_DOCUMENT);
        return chunks;
    }

    private List<float[]> embedForComparison(List<ChunkContent> chunks) {
        try {
            return chunkPort.embedDocumentChunks(chunks);
        } catch (RuntimeException exception) {
            throw new AiAssistantException(ErrorCode.AI_SERVICE_UNAVAILABLE);
        }
    }
}
