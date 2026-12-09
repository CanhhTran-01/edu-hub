package com.eduhub.aiassistant.infrastructure.adapter;

import static com.eduhub.aiassistant.application.service.AdvisorToolService.ADVISOR_REQUEST_ID_LOG_KEY;

import com.eduhub.aiassistant.application.port.KnowledgeChunkPort;
import com.eduhub.aiassistant.infrastructure.config.AiRagProperties;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.ai.embedding.*;
import org.springframework.ai.ollama.api.OllamaEmbeddingOptions;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientResponseException;

/** Một bảng chunk chứa cả vector; điều kiện nguồn được đọc trực tiếp, không dùng bản sao status trong metadata. */
@Component
@RequiredArgsConstructor
@Slf4j
public class PgVectorKnowledgeChunkAdapter implements KnowledgeChunkPort {
    private static final int COMPARISON_FETCH_SIZE = 64;
    private static final String COMPARABLE_SOURCE_IDS =
            """
            select source.id
            from knowledge_sources source join knowledge_chunks chunk on chunk.source_id = source.id
            where not source.is_deleted and source.status in ('ACTIVE', 'INACTIVE')
              and source.original_file is not null and source.embedding_model = ? and not chunk.is_deleted
            group by source.id, source.embedding_model
            having min(chunk.chunk_index) = 0 and max(chunk.chunk_index) = count(*) - 1
              and bool_and(coalesce(chunk.embedding is not null and chunk.embedding_model = source.embedding_model
                and vector_dims(chunk.embedding) = ? and chunk.token_count > 0 and vector_norm(chunk.embedding) > 0, false))
            """;
    private static final String AVAILABLE_SOURCE =
            """
            source.status = 'ACTIVE' and not source.is_deleted and not chunk.is_deleted
            and source.effective_date <= :onDate and (source.expiry_date is null or source.expiry_date >= :onDate)
            and source.embedding_model = :model and chunk.embedding_model = :model
            and chunk.embedding is not null and vector_dims(chunk.embedding) = %d
            and not exists (select 1 from knowledge_sources replacement
                where replacement.prev_source_id = source.id and replacement.status = 'ACTIVE'
                  and not replacement.is_deleted and replacement.effective_date <= :onDate)
            """;
    private final JdbcTemplate jdbcTemplate;
    private final NamedParameterJdbcTemplate namedJdbcTemplate;
    private final EmbeddingModel embeddingModel;
    private final AiRagProperties properties;
    private final Clock clock;

    @Override
    public void storeChunks(Long sourceId, String processingToken, List<ChunkContent> chunks) {
        for (int batchStart = 0; batchStart < chunks.size(); batchStart += properties.getEmbeddingBatchSize()) {
            if (Thread.currentThread().isInterrupted()) throw new IllegalStateException("Tác vụ đã bị hủy");
            int batchEnd = Math.min(chunks.size(), batchStart + properties.getEmbeddingBatchSize());
            var chunkBatch = chunks.subList(batchStart, batchEnd);
            var embeddings = embedChunkBatch(sourceId, batchStart, chunkBatch);
            var parameters = buildChunkBatchParameters(sourceId, processingToken, batchStart, chunkBatch, embeddings);
            saveChunkBatch(sourceId, batchStart, parameters);
        }
    }

    @Override
    public boolean hasComparableSources() {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "select exists (" + COMPARABLE_SOURCE_IDS + ")",
                Boolean.class,
                properties.getEmbeddingModel(),
                properties.getEmbeddingDimensions()));
    }

    @Override
    public List<float[]> embedDocumentChunks(List<ChunkContent> chunks) {
        List<float[]> embeddings = new ArrayList<>(chunks.size());
        int batchSize = properties.getEmbeddingBatchSize();
        for (int batchStart = 0; batchStart < chunks.size(); batchStart += batchSize) {
            if (Thread.currentThread().isInterrupted()) throw new IllegalStateException("Tác vụ đã bị hủy");
            int batchEnd = Math.min(chunks.size(), batchStart + batchSize);
            embeddings.addAll(embedDocumentBatch(chunks.subList(batchStart, batchEnd)));
        }
        return embeddings;
    }

    @Override
    @Transactional(readOnly = true)
    public void forEachComparableSource(Consumer<IndexedSource> compareSource) {
        // Đọc qua cursor và chỉ gom một nguồn trong RAM, kể cả khi phải xét hết kho tài liệu.
        jdbcTemplate.query(
                connection -> {
                    var statement = connection.prepareStatement(
                            """
                    with comparable_sources as (%s)
                    select source.id, source.title, source.original_filename, source.effective_date,
                        not exists (select 1 from knowledge_sources successor
                         where successor.prev_source_id = source.id and not successor.is_deleted
                           and successor.status in ('PROCESSING', 'ACTIVE', 'INACTIVE')) as can_replace,
                        chunk.content, chunk.embedding::text as vector_text
                    from comparable_sources
                    join knowledge_sources source on source.id = comparable_sources.id
                    join knowledge_chunks chunk on chunk.source_id = source.id and not chunk.is_deleted
                    order by source.id, chunk.chunk_index
                    """
                                    .formatted(COMPARABLE_SOURCE_IDS));
                    statement.setString(1, properties.getEmbeddingModel());
                    statement.setInt(2, properties.getEmbeddingDimensions());
                    statement.setFetchSize(COMPARISON_FETCH_SIZE);
                    return statement;
                },
                records -> {
                    compareIndexedSources(records, compareSource);
                    return null;
                });
    }

    private void compareIndexedSources(ResultSet records, Consumer<IndexedSource> compareSource) throws SQLException {
        IndexedSource currentSource = null;
        while (records.next()) {
            long sourceId = records.getLong("id");
            if (currentSource == null || currentSource.id() != sourceId) {
                if (currentSource != null) compareSource.accept(currentSource);
                currentSource = new IndexedSource(
                        sourceId,
                        records.getString("title"),
                        records.getString("original_filename"),
                        records.getObject("effective_date", LocalDate.class),
                        records.getBoolean("can_replace"),
                        new ArrayList<>());
            }
            currentSource
                    .chunks()
                    .add(new IndexedChunk(
                            records.getString("content"), parseStoredVector(records.getString("vector_text"))));
        }
        if (currentSource != null) compareSource.accept(currentSource);
    }

    private float[] parseStoredVector(String vectorText) {
        String[] components = vectorText.substring(1, vectorText.length() - 1).split(",");
        float[] embedding = new float[components.length];
        for (int index = 0; index < components.length; index++) {
            embedding[index] = Float.parseFloat(components[index]);
        }
        return embedding;
    }

    private List<float[]> embedChunkBatch(Long sourceId, int chunkOffset, List<ChunkContent> chunkBatch) {
        try {
            return embedDocumentBatch(chunkBatch);
        } catch (RuntimeException exception) {
            logChunkBatchFailure(sourceId, "EMBEDDING", chunkOffset, chunkBatch.size(), exception);
            throw exception;
        }
    }

    private List<float[]> embedDocumentBatch(List<ChunkContent> chunkBatch) {
        String documentPrefix = properties.usesEmbeddingGemma() ? "title: none | text: " : "";
        return embedTexts(chunkBatch.stream()
                .map(chunk -> documentPrefix + chunk.content())
                .toList());
    }

    private List<Object[]> buildChunkBatchParameters(
            Long sourceId,
            String processingToken,
            int chunkOffset,
            List<ChunkContent> chunkBatch,
            List<float[]> embeddings) {
        List<Object[]> parameters = new ArrayList<>();
        var auditTimestamp = Timestamp.valueOf(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        for (int index = 0; index < chunkBatch.size(); index++) {
            var chunk = chunkBatch.get(index);
            parameters.add(new Object[] {
                chunkOffset + index,
                chunk.content(),
                vectorLiteral(embeddings.get(index)),
                chunk.tokenCount(),
                chunk.pageNumber(),
                auditTimestamp,
                auditTimestamp,
                sourceId,
                processingToken,
                properties.getEmbeddingModel()
            });
        }
        return parameters;
    }

    private void saveChunkBatch(Long sourceId, int chunkOffset, List<Object[]> parameters) {
        // Nguồn PROCESSING chưa thể truy xuất; token ngăn worker cũ ghi sau khi nguồn bị xóa hoặc xử lý lại.
        try {
            jdbcTemplate.batchUpdate(
                    """
                        insert into knowledge_chunks(source_id, chunk_index, content, embedding, embedding_model,
                            token_count, page_number, created_at, updated_at, is_deleted)
                        select source.id, ?, ?, ?::vector, source.embedding_model, ?, ?, ?, ?, false
                        from knowledge_sources source
                        where source.id = ? and source.status = 'PROCESSING' and not source.is_deleted
                          and source.processing_token = ? and source.embedding_model = ?
                        for share of source
                        """,
                    parameters);
        } catch (RuntimeException exception) {
            logChunkBatchFailure(sourceId, "SAVE_INDEX", chunkOffset, parameters.size(), exception);
            throw exception;
        }
    }

    private void logChunkBatchFailure(
            Long sourceId, String processingStage, int chunkOffset, int chunkCount, RuntimeException exception) {
        Integer httpStatus = null;
        String sqlState = null;
        String rootCauseType = exception.getClass().getName();
        Set<Throwable> visitedCauses = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Throwable cause = exception; cause != null && visitedCauses.add(cause); cause = cause.getCause()) {
            rootCauseType = cause.getClass().getName();
            if (cause instanceof RestClientResponseException httpException)
                httpStatus = httpException.getStatusCode().value();
            if (cause instanceof SQLException sqlException) {
                String candidateSqlState = sqlException.getSQLState();
                if (candidateSqlState != null && candidateSqlState.matches("[A-Z0-9]{5}")) sqlState = candidateSqlState;
            }
        }
        // Chỉ ghi metadata chẩn đoán; message/stacktrace có thể chứa khóa API, văn bản hoặc tham số SQL.
        log.warn(
                "Không thể xử lý lô tri thức: sourceId={}, stage={}, chunkOffset={}, chunkCount={}, exceptionType={}, rootCauseType={}, httpStatus={}, sqlState={}",
                sourceId,
                processingStage,
                chunkOffset,
                chunkCount,
                exception.getClass().getName(),
                rootCauseType,
                httpStatus,
                sqlState);
    }

    @Override
    public List<RetrievedChunk> findRelevantChunks(String question, LocalDate onDate) {
        // Không gọi embedding khi chưa có nguồn khả dụng; đây vẫn là nhánh không đủ căn cứ của UC-29.
        String requestId = MDC.get(ADVISOR_REQUEST_ID_LOG_KEY);
        String embeddingModelName = properties.getEmbeddingModel();
        var parameters = profileParameters(onDate);
        int dimensions = properties.getEmbeddingDimensions();
        log.info(
                "Kiểm tra nguồn cho tra cứu tri thức Advisor: requestId={}, embeddingModel={}, dimensions={}",
                requestId,
                embeddingModelName,
                dimensions);
        String availableSource = AVAILABLE_SOURCE.formatted(dimensions);
        Boolean hasSource = namedJdbcTemplate.queryForObject(
                "select exists(select 1 from knowledge_chunks chunk join knowledge_sources source on source.id = chunk.source_id where "
                        + availableSource + ")",
                parameters,
                Boolean.class);
        if (!Boolean.TRUE.equals(hasSource)) {
            log.info("Bỏ qua embedding vì chưa có đoạn tri thức khả dụng: requestId={}", requestId);
            return List.of();
        }
        String queryText = properties.usesEmbeddingGemma() ? "task: search result | query: " + question : question;
        log.info(
                "Gọi embedding cho truy vấn tri thức Advisor: requestId={}, embeddingModel={}",
                requestId,
                embeddingModelName);
        long embeddingStartedNanos = System.nanoTime();
        float[] queryEmbedding;
        try {
            queryEmbedding = embedTexts(List.of(queryText)).getFirst();
        } catch (RuntimeException exception) {
            var rootCause = NestedExceptionUtils.getMostSpecificCause(exception);
            log.warn(
                    "Embedding truy vấn tri thức Advisor gặp lỗi: requestId={}, embeddingModel={}, durationMs={}, exceptionType={}, rootCauseType={}",
                    requestId,
                    embeddingModelName,
                    Duration.ofNanos(System.nanoTime() - embeddingStartedNanos).toMillis(),
                    exception.getClass().getName(),
                    rootCause.getClass().getName());
            throw exception;
        }
        log.info(
                "Tạo embedding truy vấn tri thức Advisor hoàn tất: requestId={}, durationMs={}",
                requestId,
                Duration.ofNanos(System.nanoTime() - embeddingStartedNanos).toMillis());
        parameters.put("embedding", vectorLiteral(queryEmbedding));
        parameters.put("minimumScore", properties.getSimilarityThreshold());
        parameters.put("topK", properties.getTopK());
        // Khớp biểu thức HNSW và chỉ cast vector đúng chiều, kể cả khi PostgreSQL quét bảng.
        String cosineDistance =
                """
                (case when vector_dims(chunk.embedding) = %1$d then chunk.embedding end)::vector(%1$d)
                <=> cast(:embedding as vector(%1$d))
                """
                        .strip()
                        .formatted(dimensions);
        return namedJdbcTemplate.query(
                """
                select chunk.id, chunk.source_id, source.title, chunk.page_number,
                    chunk.content, chunk.token_count, source.effective_date,
                    1 - (%1$s) as relevance_score
                from knowledge_chunks chunk join knowledge_sources source on source.id = chunk.source_id
                where %2$s
                 and (%1$s) <= (1 - :minimumScore)
                order by %1$s, chunk.id limit :topK
                """
                        .formatted(cosineDistance, availableSource),
                parameters,
                (record, index) -> new RetrievedChunk(
                        record.getLong("id"),
                        record.getLong("source_id"),
                        record.getString("title"),
                        record.getObject("page_number", Integer.class),
                        record.getString("content"),
                        record.getInt("token_count"),
                        record.getDouble("relevance_score"),
                        record.getObject("effective_date", LocalDate.class)));
    }

    @Override
    public Set<Long> lockAvailableChunkIds(List<Long> chunkIds, LocalDate onDate) {
        if (chunkIds.isEmpty()) return Set.of();
        var parameters = profileParameters(onDate);
        parameters.put("chunkIds", chunkIds);
        // Gọi trong transaction ghi lịch sử; khóa đọc nguồn đến commit để không lưu trích dẫn vừa bị vô hiệu hóa.
        return new HashSet<>(namedJdbcTemplate.queryForList(
                "select chunk.id from knowledge_chunks chunk join knowledge_sources source on source.id = chunk.source_id where "
                        + AVAILABLE_SOURCE.formatted(properties.getEmbeddingDimensions())
                        + " and chunk.id in (:chunkIds) order by source.id, chunk.id for share of source",
                parameters,
                Long.class));
    }

    @Override
    public void deleteUnpublishedChunks(Long sourceId) {
        jdbcTemplate.update(
                """
                delete from knowledge_chunks chunk where chunk.source_id = ?
                  and not exists (select 1 from message_chunk_references reference where reference.chunk_id = chunk.id)
                  and exists (select 1 from knowledge_sources source where source.id = chunk.source_id
                      and source.status in ('PROCESSING', 'FAILED'))
                """,
                sourceId);
    }

    @Override
    public void removeSourceVectors(Long sourceId) {
        jdbcTemplate.update(
                "update knowledge_chunks set embedding = null, is_deleted = true, updated_at = ? where source_id = ?",
                Timestamp.valueOf(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC)),
                sourceId);
    }

    @Override
    public long countChunks(Long sourceId) {
        Long chunkCount = jdbcTemplate.queryForObject(
                "select count(*) from knowledge_chunks where source_id = ? and not is_deleted", Long.class, sourceId);
        return chunkCount == null ? 0 : chunkCount;
    }

    @Override
    public boolean hasCompleteIndex(Long sourceId) {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                """
                select count(*) > 0 and min(chunk.chunk_index) = 0 and max(chunk.chunk_index) = count(*) - 1
                    and bool_and(coalesce(chunk.embedding is not null and chunk.token_count > 0
                    and chunk.embedding_model = source.embedding_model
                    and vector_dims(chunk.embedding) = ? and vector_norm(chunk.embedding) > 0, false))
                from knowledge_chunks chunk join knowledge_sources source on source.id = chunk.source_id
                where source.id = ? and source.embedding_model = ? and not chunk.is_deleted
                """,
                Boolean.class,
                properties.getEmbeddingDimensions(),
                sourceId,
                properties.getEmbeddingModel()));
    }

    private Map<String, Object> profileParameters(LocalDate onDate) {
        var parameters = new HashMap<String, Object>();
        parameters.put("onDate", onDate);
        parameters.put("model", properties.getEmbeddingModel());
        return parameters;
    }

    private List<float[]> embedTexts(List<String> texts) {
        var options = OllamaEmbeddingOptions.builder()
                .model(properties.getEmbeddingModel())
                .truncate(false)
                .build();
        var embeddings = embeddingModel.call(new EmbeddingRequest(texts, options)).getResults().stream()
                .sorted(Comparator.comparingInt(Embedding::getIndex))
                .toList();
        if (embeddings.size() != texts.size()) throw new IllegalStateException("Dịch vụ embedding trả thiếu vector");
        List<float[]> vectors = new ArrayList<>();
        for (int index = 0; index < embeddings.size(); index++) {
            if (embeddings.get(index).getIndex() != index)
                throw new IllegalStateException("Thứ tự vector không hợp lệ");
            float[] vector = embeddings.get(index).getOutput();
            if (vector == null || vector.length != properties.getEmbeddingDimensions())
                throw new IllegalStateException("Số chiều vector không khớp cấu hình embedding");
            double squaredLength = 0;
            for (float component : vector) {
                if (!Float.isFinite(component)) throw new IllegalStateException("Vector chứa thành phần không hữu hạn");
                squaredLength += (double) component * component;
            }
            if (squaredLength == 0) throw new IllegalStateException("Vector không có độ dài");
            vectors.add(vector);
        }
        return vectors;
    }

    private String vectorLiteral(float[] vector) {
        List<String> components = new ArrayList<>(vector.length);
        for (float component : vector) components.add(Float.toString(component));
        return components.stream().collect(Collectors.joining(",", "[", "]"));
    }
}
