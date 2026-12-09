package com.eduhub.aiassistant.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.eduhub.aiassistant.api.dto.response.KnowledgeSourceUploadWarningResponse.SimilarSourceResponse;
import com.eduhub.aiassistant.application.port.DocumentChunkingPort;
import com.eduhub.aiassistant.application.port.KnowledgeChunkPort;
import com.eduhub.aiassistant.application.port.KnowledgeChunkPort.ChunkContent;
import com.eduhub.aiassistant.application.port.KnowledgeChunkPort.IndexedChunk;
import com.eduhub.aiassistant.application.port.KnowledgeChunkPort.IndexedSource;
import com.eduhub.aiassistant.infrastructure.adapter.KnowledgeDocumentTextExtractor;
import com.eduhub.aiassistant.infrastructure.config.AiRagProperties;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class KnowledgeSourceSimilarityServiceTest {
    private static final String SHARED_TEXT = "Quy chế đào tạo áp dụng theo từng khóa";
    private final KnowledgeChunkPort chunkPort = mock(KnowledgeChunkPort.class);
    private final DocumentChunkingPort chunkingPort = mock(DocumentChunkingPort.class);
    private final AiRagProperties properties = new AiRagProperties();
    private final KnowledgeSourceSimilarityService service = new KnowledgeSourceSimilarityService(
            new KnowledgeDocumentTextExtractor(properties), chunkingPort, chunkPort, properties);

    @Test
    void ranksAllMatchesUsingBothCoverageDirectionsAndNoWrites() {
        properties.setDocumentSimilarityThreshold(0.90);
        when(chunkPort.hasComparableSources()).thenReturn(true);
        var uploadChunks = List.of(new ChunkContent(SHARED_TEXT, null, 10));
        when(chunkingPort.chunk(SHARED_TEXT, null)).thenReturn(uploadChunks);
        when(chunkPort.embedDocumentChunks(uploadChunks)).thenReturn(List.of(new float[] {1, 0}));
        doAnswer(invocation -> {
                    Consumer<IndexedSource> compareSource = invocation.getArgument(0);
                    compareSource.accept(indexedSource(
                            7L,
                            new IndexedChunk(SHARED_TEXT, new float[] {1, 0}),
                            new IndexedChunk(SHARED_TEXT, new float[] {0, 1})));
                    compareSource.accept(indexedSource(6L, new IndexedChunk("Học phí", new float[] {1, 0})));
                    compareSource.accept(indexedSource(9L, new IndexedChunk(SHARED_TEXT, new float[] {1, 0})));
                    compareSource.accept(indexedSource(8L, new IndexedChunk(SHARED_TEXT, new float[] {0, 1})));
                    return null;
                })
                .when(chunkPort)
                .forEachComparableSource(any());

        var sources = service.findSimilarSources("quy-che.txt", SHARED_TEXT.getBytes(StandardCharsets.UTF_8));
        assertThat(sources).extracting(SimilarSourceResponse::id).containsExactly(9L, 7L);
        assertThat(sources).extracting(SimilarSourceResponse::similarityPercent).containsExactly(100.0, 90.0);
        verify(chunkPort).hasComparableSources();
        verify(chunkPort).embedDocumentChunks(uploadChunks);
        verify(chunkPort).forEachComparableSource(any());
        verifyNoMoreInteractions(chunkPort);
    }

    @Test
    void skipsPreviewEmbeddingWhenNoComparableSourcesExist() {
        assertThat(service.findSimilarSources("quy-che.txt", SHARED_TEXT.getBytes(StandardCharsets.UTF_8)))
                .isEmpty();
        verifyNoInteractions(chunkingPort);
        verify(chunkPort).hasComparableSources();
        verifyNoMoreInteractions(chunkPort);
    }

    private IndexedSource indexedSource(long sourceId, IndexedChunk... chunks) {
        return new IndexedSource(sourceId, "Quy chế", "quy-che.txt", null, true, List.of(chunks));
    }
}
