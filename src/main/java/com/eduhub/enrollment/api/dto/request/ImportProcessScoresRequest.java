package com.eduhub.enrollment.api.dto.request;

import org.springframework.web.multipart.MultipartFile;

public record ImportProcessScoresRequest(MultipartFile file) {}
