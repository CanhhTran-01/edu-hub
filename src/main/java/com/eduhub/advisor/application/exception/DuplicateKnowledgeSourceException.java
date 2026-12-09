package com.eduhub.advisor.application.exception;

import com.eduhub.advisor.api.dto.response.KnowledgeSourceUploadWarningResponse.SourceResponse;
import com.eduhub.shared.exception.ErrorCode;
import lombok.Getter;

@Getter
public class DuplicateKnowledgeSourceException extends AiAssistantException {
    private final SourceResponse duplicateSource;

    public DuplicateKnowledgeSourceException(SourceResponse duplicateSource) {
        super(
                ErrorCode.KNOWLEDGE_SOURCE_DUPLICATE,
                "file",
                "Tệp đã tồn tại ở nguồn #" + duplicateSource.id() + ": " + duplicateSource.title());
        this.duplicateSource = duplicateSource;
    }
}
