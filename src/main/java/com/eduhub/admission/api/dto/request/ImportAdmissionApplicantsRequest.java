package com.eduhub.admission.api.dto.request;

import lombok.Builder;
import org.springframework.web.multipart.MultipartFile;

@Builder
public record ImportAdmissionApplicantsRequest(long expectedRevision, MultipartFile file) {}
