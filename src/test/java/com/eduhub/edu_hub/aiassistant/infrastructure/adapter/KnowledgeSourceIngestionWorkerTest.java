package com.eduhub.edu_hub.aiassistant.infrastructure.adapter;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.eduhub.edu_hub.aiassistant.application.port.DocumentChunkingPort;
import com.eduhub.edu_hub.aiassistant.application.port.KnowledgeChunkPort;
import com.eduhub.edu_hub.aiassistant.application.port.KnowledgeChunkPort.ChunkContent;
import com.eduhub.edu_hub.aiassistant.application.service.KnowledgeSourceIngestionService;
import com.eduhub.edu_hub.aiassistant.application.service.KnowledgeSourceIngestionService.IngestionTask;
import com.eduhub.edu_hub.aiassistant.infrastructure.adapter.KnowledgeDocumentTextExtractor.DocumentPage;
import com.eduhub.edu_hub.aiassistant.infrastructure.config.AiRagProperties;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

class KnowledgeSourceIngestionWorkerTest {
    private final KnowledgeSourceIngestionService ingestionService = mock(KnowledgeSourceIngestionService.class);
    private final KnowledgeDocumentTextExtractor textExtractor = mock(KnowledgeDocumentTextExtractor.class);
    private final DocumentChunkingPort chunkingPort = mock(DocumentChunkingPort.class);
    private final KnowledgeChunkPort chunkPort = mock(KnowledgeChunkPort.class);
    private final ThreadPoolTaskExecutor executor = mock(ThreadPoolTaskExecutor.class);
    private final AiRagProperties properties = new AiRagProperties();
    private final IngestionTask task = new IngestionTask(9L, "processing-attempt", "quy-che.pdf", new byte[] {1});
    private final KnowledgeSourceIngestionWorker worker = new KnowledgeSourceIngestionWorker(
            ingestionService, textExtractor, chunkingPort, chunkPort, properties, executor);

    @BeforeEach
    void preparePendingSource() {
        properties.setMaximumChunks(2);
        when(ingestionService.findPendingSources()).thenReturn(List.of(task.sourceId()));
        when(ingestionService.claimSource(task.sourceId())).thenReturn(task);
        // Chạy worker ngay trên thread kiểm thử để kiểm tra luồng công khai mà không chờ scheduler thật.
        when(executor.submit(any(Runnable.class))).thenAnswer(invocation -> {
            invocation.getArgument(0, Runnable.class).run();
            return CompletableFuture.completedFuture(null);
        });
    }

    @Test
    void activatesOnlyAfterEveryPageHasBeenIndexedAtTheChunkLimit() {
        var firstChunk = new ChunkContent("Quy chế học tập", 1, 10);
        var secondChunk = new ChunkContent("Điều kiện học phần", 2, 12);
        when(textExtractor.extractPages(task.filename(), task.originalFile()))
                .thenReturn(
                        List.of(new DocumentPage(1, firstChunk.content()), new DocumentPage(2, secondChunk.content())));
        when(chunkingPort.chunk(firstChunk.content(), 1)).thenReturn(List.of(firstChunk));
        when(chunkingPort.chunk(secondChunk.content(), 2)).thenReturn(List.of(secondChunk));

        worker.processPendingSources();

        var indexingOrder = inOrder(chunkPort, ingestionService);
        indexingOrder
                .verify(chunkPort)
                .storeChunks(task.sourceId(), task.processingToken(), List.of(firstChunk, secondChunk));
        indexingOrder.verify(ingestionService).completeSource(task, 2);
        verify(ingestionService, never()).failSource(any(), anyString());
    }

    @Test
    void sensitiveContentOnALaterPagePreventsIndexingEarlierChunks() {
        var firstChunk = new ChunkContent("Quy chế học tập", 1, 10);
        String sensitiveText = "Thông tin định danh 123456789012";
        when(textExtractor.extractPages(task.filename(), task.originalFile()))
                .thenReturn(List.of(new DocumentPage(1, firstChunk.content()), new DocumentPage(2, sensitiveText)));
        when(chunkingPort.chunk(firstChunk.content(), 1)).thenReturn(List.of(firstChunk));

        worker.processPendingSources();

        verify(ingestionService)
                .failSource(
                        task,
                        "Phát hiện mẫu định danh cá nhân hoặc thông tin xác thực. Chỉ nạp tài liệu quy chế phù hợp.");
        verify(chunkingPort, never()).chunk(sensitiveText, 2);
        verifyNoInteractions(chunkPort);
        verify(ingestionService, never()).completeSource(any(), anyInt());
    }

    @Test
    void exceedingTheChunkLimitDoesNotStoreAPartialIndex() {
        when(textExtractor.extractPages(task.filename(), task.originalFile()))
                .thenReturn(List.of(new DocumentPage(1, "Quy chế"), new DocumentPage(2, "Học phần")));
        when(chunkingPort.chunk("Quy chế", 1))
                .thenReturn(List.of(new ChunkContent("Đoạn đầu", 1, 5), new ChunkContent("Đoạn tiếp", 1, 5)));
        when(chunkingPort.chunk("Học phần", 2)).thenReturn(List.of(new ChunkContent("Đoạn cuối", 2, 5)));

        worker.processPendingSources();

        verify(ingestionService).failSource(task, "Tài liệu vượt giới hạn số đoạn xử lý. Vui lòng tách tài liệu.");
        verifyNoInteractions(chunkPort);
        verify(ingestionService, never()).completeSource(any(), anyInt());
    }

    @Test
    void documentWithoutChunksFailsWithoutActivatingTheSource() {
        when(textExtractor.extractPages(task.filename(), task.originalFile()))
                .thenReturn(List.of(new DocumentPage(1, "")));
        when(chunkingPort.chunk("", 1)).thenReturn(List.of());

        worker.processPendingSources();

        verify(ingestionService)
                .failSource(task, "Không trích xuất được văn bản. PDF dạng ảnh scan chưa được hỗ trợ OCR.");
        verifyNoInteractions(chunkPort);
        verify(ingestionService, never()).completeSource(any(), anyInt());
    }

    @Test
    void indexingFailureDoesNotActivateTheSource() {
        var chunk = new ChunkContent("Quy chế học tập", 1, 10);
        when(textExtractor.extractPages(task.filename(), task.originalFile()))
                .thenReturn(List.of(new DocumentPage(1, chunk.content())));
        when(chunkingPort.chunk(chunk.content(), 1)).thenReturn(List.of(chunk));
        doThrow(new IllegalStateException("Dịch vụ chỉ mục không sẵn sàng"))
                .when(chunkPort)
                .storeChunks(task.sourceId(), task.processingToken(), List.of(chunk));

        worker.processPendingSources();

        verify(ingestionService)
                .failSource(task, "Dịch vụ embedding hoặc lưu chỉ mục thất bại. Vui lòng yêu cầu xử lý lại.");
        verify(ingestionService, never()).completeSource(any(), anyInt());
    }
}
