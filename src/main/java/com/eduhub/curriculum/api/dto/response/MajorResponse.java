package com.eduhub.curriculum.api.dto.response;

import com.eduhub.curriculum.domain.enums.CatalogStatus;

public record MajorResponse(Long id, String majorCode, String majorName, CatalogStatus status) {}
