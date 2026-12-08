package com.eduhub.admission.api.mapper;

import com.eduhub.admission.api.dto.response.AdmissionScenarioResponse;
import com.eduhub.admission.domain.model.ClassDivisionScenario;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface AdmissionScenarioResponseMapper {
    AdmissionScenarioResponse toScenarioResponse(ClassDivisionScenario scenario);
}
