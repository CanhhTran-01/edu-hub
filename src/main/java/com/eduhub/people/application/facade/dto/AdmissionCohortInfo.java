package com.eduhub.people.application.facade.dto;

import lombok.Builder;

@Builder
public record AdmissionCohortInfo(Long id, String cohortCode, Integer codeSequence) {}
