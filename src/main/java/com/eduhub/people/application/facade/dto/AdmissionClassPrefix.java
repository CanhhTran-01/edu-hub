package com.eduhub.people.application.facade.dto;

import lombok.Builder;

@Builder
public record AdmissionClassPrefix(Long majorId, String majorCode, String majorName, String prefix) {}
