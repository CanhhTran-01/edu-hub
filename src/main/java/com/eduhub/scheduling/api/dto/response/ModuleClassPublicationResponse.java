package com.eduhub.scheduling.api.dto.response;

import java.util.List;

public record ModuleClassPublicationResponse(
        Long semesterId, int changedClassCount, List<ModuleClassResponse> moduleClasses) {}
