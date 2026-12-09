package com.eduhub.aiassistant.api.dto.response;

public sealed interface KnowledgeSourceUploadResponse
        permits KnowledgeSourceResponse, KnowledgeSourceUploadWarningResponse {}
