package com.eduhub.admission.application.mapper;

import com.eduhub.admission.domain.model.AdmissionApplicant;
import com.eduhub.admission.infrastructure.spreadsheet.AdmissionSpreadsheetApplicant;
import org.mapstruct.*;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface AdmissionApplicantImportMapper {
    AdmissionApplicant fromSpreadsheetApplicant(AdmissionSpreadsheetApplicant spreadsheetApplicant);
}
