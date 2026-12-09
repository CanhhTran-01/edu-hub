package com.eduhub.aiassistant.api.dto.response;

import com.eduhub.aiassistant.domain.enums.KnowledgeSourceUploadWarningStatus;
import java.time.LocalDate;
import java.util.List;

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
            double similarityPercent,
            boolean canReplace) {}
}
