package com.eduhub.advisor.api.dto.response;

public sealed interface KnowledgeSourceUploadResponse
        permits KnowledgeSourceResponse, KnowledgeSourceUploadWarningResponse {}
