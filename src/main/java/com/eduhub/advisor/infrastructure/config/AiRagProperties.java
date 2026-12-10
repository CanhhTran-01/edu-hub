package com.eduhub.advisor.infrastructure.config;

import jakarta.validation.constraints.*;
import java.time.Duration;
import java.util.Locale;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

@Getter
@Setter
@ConfigurationProperties(prefix = "eduhub.ai.rag")
@Validated
public class AiRagProperties {
    private static final String BGE_M3 = "bge-m3";
    private static final String EMBEDDING_GEMMA = "embeddinggemma";
    private static final int BGE_M3_DIMENSIONS = 1024;
    private static final int EMBEDDING_GEMMA_DIMENSIONS = 768;
    private static final Duration MAXIMUM_REQUEST_TIMEOUT = Duration.ofMinutes(10);

    @Min(1)
    @Max(100)
    private int topK = 3;

    @DecimalMin("0.0")
    @DecimalMax("1.0")
    private double similarityThreshold = 0.70;

    @DecimalMin("0.0")
    @DecimalMax("1.0")
    private double documentSimilarityThreshold = 0.65;

    @DecimalMin("0.0")
    @DecimalMax("1.0")
    private double documentSemanticMatchThreshold = 0.70;

    @Min(100)
    @Max(2000)
    private int chunkSize = 800;

    @Min(0)
    private int chunkOverlap = 100;

    private DataSize maxFileSize = DataSize.ofMegabytes(20);

    @NotBlank
    private String fallbackMessage;

    @NotBlank
    private String embeddingModel = BGE_M3;

    private int embeddingDimensions = BGE_M3_DIMENSIONS;

    @Min(1)
    @Max(20)
    private int maximumContextChunks = 5;

    @Min(100)
    private int contextTokenLimit = 4000;

    // Mỗi cặp gồm hai tin nhắn, tổng số tin phải nằm trong giới hạn int của PageRequest.
    @Min(1)
    @Max(Integer.MAX_VALUE / 2)
    private int memoryExchangeLimit = 5;

    @Min(100)
    private int memoryTokenLimit = 2000;

    @Min(1)
    private int questionsPerMinute = 10;

    @Min(1)
    private int maximumExtractedCharacters = 2000000;

    @Min(1)
    private int maximumChunks = 2000;

    @Min(1)
    @Max(100)
    private int embeddingBatchSize = 32;

    @NotNull
    private Duration requestTimeout = MAXIMUM_REQUEST_TIMEOUT;

    @NotNull
    private Duration ingestionTimeout = Duration.ofMinutes(10);

    @AssertTrue(message = "Số token lặp giữa các chunk phải nhỏ hơn kích thước chunk")
    public boolean isChunkOverlapValid() {
        return chunkOverlap < chunkSize;
    }

    @AssertTrue(message = "Model embedding phải là bge-m3 với 1024 chiều hoặc embeddinggemma với 768 chiều")
    public boolean isEmbeddingConfigurationValid() {
        return switch (embeddingModelFamily(embeddingModel)) {
            case BGE_M3 -> embeddingDimensions == BGE_M3_DIMENSIONS;
            case EMBEDDING_GEMMA -> embeddingDimensions == EMBEDDING_GEMMA_DIMENSIONS;
            default -> false;
        };
    }

    public boolean usesEmbeddingGemma() {
        return EMBEDDING_GEMMA.equals(embeddingModelFamily(embeddingModel));
    }

    public static boolean isSupportedEmbeddingModel(String modelName) {
        String family = embeddingModelFamily(modelName);
        return BGE_M3.equals(family) || EMBEDDING_GEMMA.equals(family);
    }

    private static String embeddingModelFamily(String modelName) {
        if (modelName == null) return "";
        String nameWithTag = modelName.substring(modelName.lastIndexOf('/') + 1);
        int tagSeparator = nameWithTag.indexOf(':');
        String name = tagSeparator < 0 ? nameWithTag : nameWithTag.substring(0, tagSeparator);
        return name.toLowerCase(Locale.ROOT);
    }

    @AssertTrue(message = "Thời hạn AI phải dương và dung lượng tệp phải từ 1 byte đến 20 MB")
    public boolean isResourceConfigurationValid() {
        return requestTimeout != null
                && requestTimeout.compareTo(Duration.ofMillis(1)) >= 0
                && requestTimeout.compareTo(MAXIMUM_REQUEST_TIMEOUT) <= 0
                && ingestionTimeout != null
                && !ingestionTimeout.isNegative()
                && !ingestionTimeout.isZero()
                && ingestionTimeout.toMillis() >= 1
                && maxFileSize != null
                && maxFileSize.toBytes() > 0
                && maxFileSize.toBytes() <= DataSize.ofMegabytes(20).toBytes();
    }
}
