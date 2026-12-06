package com.eduhub.edu_hub.aiassistant.infrastructure.adapter;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.eduhub.edu_hub.aiassistant.application.port.KnowledgeChunkPort.ChunkContent;
import com.eduhub.edu_hub.aiassistant.infrastructure.config.AiRagProperties;
import java.sql.SQLException;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.*;
import org.springframework.ai.ollama.api.OllamaEmbeddingOptions;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.client.HttpClientErrorException;

class PgVectorKnowledgeChunkAdapterTest {
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    NamedParameterJdbcTemplate namedJdbc = mock(NamedParameterJdbcTemplate.class);
    EmbeddingModel model = mock(EmbeddingModel.class);
    AiRagProperties properties = new AiRagProperties();
    Clock clock = Clock.fixed(Instant.parse("2026-11-18T17:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
    PgVectorKnowledgeChunkAdapter adapter =
            new PgVectorKnowledgeChunkAdapter(jdbc, namedJdbc, model, properties, clock);
    Logger adapterLogger = (Logger) LoggerFactory.getLogger(PgVectorKnowledgeChunkAdapter.class);
    ListAppender<ILoggingEvent> diagnosticLogs = new ListAppender<>();

    @BeforeEach
    void captureDiagnosticLogs() {
        diagnosticLogs.start();
        adapterLogger.addAppender(diagnosticLogs);
    }

    @AfterEach
    void releaseDiagnosticLogs() {
        adapterLogger.detachAppender(diagnosticLogs);
        diagnosticLogs.stop();
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void noAvailableSourceSkipsEmbeddingEntirely() {
        when(namedJdbc.queryForObject(anyString(), anyMap(), eq(Boolean.class))).thenReturn(false);
        assertThat(adapter.findRelevantChunks("Quy chế?", LocalDate.now(clock))).isEmpty();
        verifyNoInteractions(model);
        var sql = ArgumentCaptor.forClass(String.class);
        verify(namedJdbc).queryForObject(sql.capture(), anyMap(), eq(Boolean.class));
        assertThat(sql.getValue())
                .contains(
                        "source.status = 'ACTIVE'",
                        "source.effective_date <= :onDate",
                        "source.expiry_date",
                        "source.embedding_model = :model",
                        "replacement.prev_source_id");
    }

    @ParameterizedTest
    @CsvSource({"bge-m3, 1024", "embeddinggemma:300m, 768"})
    @SuppressWarnings({"rawtypes", "unchecked"})
    void queryUsesTheConfiguredEmbeddingAndGuardsTheDimensionSpecificCosineSearch(
            String embeddingModelName, int dimensions) {
        properties.setEmbeddingModel(embeddingModelName);
        properties.setEmbeddingDimensions(dimensions);
        when(namedJdbc.queryForObject(anyString(), anyMap(), eq(Boolean.class))).thenReturn(true);
        when(model.call(any())).thenReturn(response());
        when(namedJdbc.query(anyString(), anyMap(), any(RowMapper.class))).thenReturn(List.of());
        adapter.findRelevantChunks("Quy chế?", LocalDate.now(clock));
        var request = ArgumentCaptor.forClass(EmbeddingRequest.class);
        verify(model).call(request.capture());
        var options = (OllamaEmbeddingOptions) request.getValue().getOptions();
        assertThat(options.getModel()).isEqualTo(embeddingModelName);
        assertThat(options.getTruncate()).isFalse();
        assertThat(request.getValue().getInstructions())
                .containsExactly(dimensions == 768 ? "task: search result | query: Quy chế?" : "Quy chế?");

        var sql = ArgumentCaptor.forClass(String.class);
        var parameters = ArgumentCaptor.forClass(Map.class);
        verify(namedJdbc).query(sql.capture(), parameters.capture(), any(RowMapper.class));
        assertThat(sql.getValue())
                .contains(
                        "source.embedding_model = :model",
                        "chunk.embedding_model = :model",
                        "(case when vector_dims(chunk.embedding) = %1$d then chunk.embedding end)::vector(%1$d)"
                                .formatted(dimensions))
                .doesNotContain("embedding_model_version");
        assertThat(parameters.getValue()).containsEntry("model", embeddingModelName);
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void insertKeepsSourceProcessingTokenAndVectorsOnTheSameChunkRow() {
        properties.setEmbeddingModel("embeddinggemma:300m");
        properties.setEmbeddingDimensions(768);
        when(model.call(any())).thenReturn(response());
        adapter.storeChunks(9L, "attempt", List.of(new ChunkContent("Nội dung quy chế.", 2, 10)));
        var sql = ArgumentCaptor.forClass(String.class);
        var parameters = ArgumentCaptor.forClass(List.class);
        verify(jdbc).batchUpdate(sql.capture(), parameters.capture());
        assertThat(sql.getValue())
                .contains(
                        "insert into knowledge_chunks",
                        "source.status = 'PROCESSING'",
                        "source.processing_token = ?",
                        "source.embedding_model = ?",
                        "for share of source")
                .doesNotContain("section_title", "embedding_model_version");
        Object[] chunkParameters = (Object[]) parameters.getValue().getFirst();
        assertThat(chunkParameters).hasSize(10);
        assertThat(chunkParameters[0]).isEqualTo(0);
        assertThat(chunkParameters[1]).isEqualTo("Nội dung quy chế.");
        assertThat(chunkParameters[3]).isEqualTo(10);
        assertThat(chunkParameters[4]).isEqualTo(2);
        assertThat(chunkParameters[7]).isEqualTo(9L);
        assertThat(chunkParameters[8]).isEqualTo("attempt");
        assertThat(chunkParameters[9]).isEqualTo(properties.getEmbeddingModel());
        var request = ArgumentCaptor.forClass(EmbeddingRequest.class);
        verify(model).call(request.capture());
        assertThat(request.getValue().getInstructions()).containsExactly("title: none | text: Nội dung quy chế.");
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void chunkIndicesAndProcessingIdentityRemainContinuousAcrossEmbeddingBatches() {
        properties.setEmbeddingBatchSize(2);
        float[] firstVector = new float[properties.getEmbeddingDimensions()];
        firstVector[0] = 1;
        float[] secondVector = new float[properties.getEmbeddingDimensions()];
        secondVector[0] = 2;
        float[] thirdVector = new float[properties.getEmbeddingDimensions()];
        thirdVector[0] = 3;
        when(model.call(any()))
                .thenReturn(
                        new EmbeddingResponse(List.of(new Embedding(secondVector, 1), new Embedding(firstVector, 0))),
                        new EmbeddingResponse(List.of(new Embedding(thirdVector, 0))));

        adapter.storeChunks(
                9L,
                "attempt",
                List.of(
                        new ChunkContent("Quy chế đầu", 1, 10),
                        new ChunkContent("Quy chế tiếp", 2, 11),
                        new ChunkContent("Quy chế cuối", 3, 12)));

        var batches = ArgumentCaptor.forClass(List.class);
        verify(jdbc, times(2)).batchUpdate(anyString(), batches.capture());
        assertThat(batches.getAllValues()).extracting(List::size).containsExactly(2, 1);
        List<Object[]> chunkParameters = batches.getAllValues().stream()
                .flatMap(batch -> batch.stream())
                .map(parameters -> (Object[]) parameters)
                .toList();
        assertThat(chunkParameters).extracting(parameters -> parameters[0]).containsExactly(0, 1, 2);
        assertThat(chunkParameters)
                .extracting(parameters -> parameters[1])
                .containsExactly("Quy chế đầu", "Quy chế tiếp", "Quy chế cuối");
        assertThat(chunkParameters).allSatisfy(parameters -> {
            assertThat(parameters[7]).isEqualTo(9L);
            assertThat(parameters[8]).isEqualTo("attempt");
            assertThat(parameters[9]).isEqualTo(properties.getEmbeddingModel());
        });
        for (int index = 0; index < chunkParameters.size(); index++) {
            assertThat((String) chunkParameters.get(index)[2]).startsWith("[" + (index + 1) + ".0,");
        }
    }

    @Test
    void invalidVectorDimensionsAreRejectedBeforeWritingAChunk() {
        var wrongVector = new float[768];
        wrongVector[0] = 1;
        when(model.call(any())).thenReturn(new EmbeddingResponse(List.of(new Embedding(wrongVector, 0))));

        assertThatThrownBy(() -> adapter.storeChunks(9L, "attempt", List.of(new ChunkContent("Quy chế", 1, 10))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Số chiều vector");

        verifyNoInteractions(jdbc);
    }

    @Test
    void completeIndexRequiresTheConfiguredSourceModelAndMatchingChunkDimension() {
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), eq(1024), eq(9L), eq("bge-m3")))
                .thenReturn(true);
        assertThat(adapter.hasCompleteIndex(9L)).isTrue();

        var sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).queryForObject(sql.capture(), eq(Boolean.class), eq(1024), eq(9L), eq("bge-m3"));
        assertThat(sql.getValue())
                .contains(
                        "source.embedding_model = ?",
                        "chunk.embedding_model = source.embedding_model",
                        "vector_dims(chunk.embedding) = ?")
                .doesNotContain("embedding_model_version");
    }

    @Test
    void logsWrappedProviderStatusWithoutDocumentOrExceptionContentAndDoesNotWriteChunks() {
        String privateDocumentContent = "Nội dung tài liệu không được ghi vào log";
        String privateProviderContent = "Nội dung phản hồi provider không được ghi vào log";
        var providerFailure = new HttpClientErrorException(HttpStatus.TOO_MANY_REQUESTS, privateProviderContent);
        var embeddingFailure = new IllegalStateException(privateProviderContent, providerFailure);
        when(model.call(any())).thenThrow(embeddingFailure);

        assertThatThrownBy(() ->
                        adapter.storeChunks(9L, "attempt", List.of(new ChunkContent(privateDocumentContent, 2, 10))))
                .isSameAs(embeddingFailure);

        verifyNoInteractions(jdbc);
        assertThat(diagnosticLogs.list).singleElement().satisfies(event -> {
            assertThat(event.getFormattedMessage())
                    .contains(
                            "sourceId=9",
                            "stage=EMBEDDING",
                            "chunkOffset=0",
                            "chunkCount=1",
                            "httpStatus=429",
                            "rootCauseType=org.springframework.web.client.HttpClientErrorException")
                    .doesNotContain(privateDocumentContent, privateProviderContent);
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    @Test
    void logsStorageSqlStateWithoutSqlParametersOrExceptionContentAndPreservesFailure() {
        String privateDocumentContent = "Nội dung chunk không được ghi vào log";
        String privateDatabaseContent = "Tham số SQL không được ghi vào log";
        var storageFailure = new DataIntegrityViolationException(
                privateDatabaseContent, new SQLException(privateDatabaseContent, "23505"));
        when(model.call(any())).thenReturn(response());
        doThrow(storageFailure).when(jdbc).batchUpdate(anyString(), anyList());

        assertThatThrownBy(() ->
                        adapter.storeChunks(9L, "attempt", List.of(new ChunkContent(privateDocumentContent, 2, 10))))
                .isSameAs(storageFailure);

        assertThat(diagnosticLogs.list).singleElement().satisfies(event -> {
            assertThat(event.getFormattedMessage())
                    .contains("sourceId=9", "stage=SAVE_INDEX", "sqlState=23505", "rootCauseType=java.sql.SQLException")
                    .doesNotContain(privateDocumentContent, privateDatabaseContent);
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    private EmbeddingResponse response() {
        float[] vector = new float[properties.getEmbeddingDimensions()];
        vector[0] = 1;
        return new EmbeddingResponse(List.of(new Embedding(vector, 0)));
    }
}
