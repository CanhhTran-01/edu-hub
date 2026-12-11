package com.eduhub.advisor.api.dto.response;

import com.eduhub.advisor.domain.enums.KnowledgeSourceUploadWarningStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.annotation.JsonSerialize;

public record KnowledgeSourceUploadWarningResponse(
        KnowledgeSourceUploadWarningStatus status,
        SourceResponse duplicateSource,
        List<SimilarSourceResponse> similarSources)
        implements KnowledgeSourceUploadResponse {

    public record SourceResponse(Long id, String title, String originalFilename, LocalDate effectiveDate) {}

    public record SimilarSourceResponse(
            Long id,
            String title,
            String originalFilename,
            LocalDate effectiveDate,
            @JsonSerialize(using = SimilarityPercentSerializer.class) double similarityPercent,
            boolean canReplace) {}

    /** Chỉ làm tròn khi ghi JSON để giữ điểm gốc dùng khi sắp xếp. */
    static final class SimilarityPercentSerializer extends ValueSerializer<Double> {
        @Override
        public void serialize(Double similarityPercent, JsonGenerator generator, SerializationContext context) {
            generator.writeNumber(BigDecimal.valueOf(similarityPercent).setScale(1, RoundingMode.HALF_UP));
        }
    }
}
