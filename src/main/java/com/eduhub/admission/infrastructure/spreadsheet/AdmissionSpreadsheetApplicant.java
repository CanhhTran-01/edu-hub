package com.eduhub.admission.infrastructure.spreadsheet;

import com.eduhub.admission.domain.enums.AdmissionApplicantStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.*;

/** Dữ liệu một dòng đã parse từ file được import, chưa phải entity, chưa được đối chiếu danh tính trong hệ thống. */
@Data
@Builder
public class AdmissionSpreadsheetApplicant {
    private int rowNumber;
    private String applicationCode;
    private String citizenId;
    private String fullName;
    private LocalDate dateOfBirth;
    private String gender;
    private String email;
    private String phone;
    private BigDecimal entranceScore;

    @Builder.Default
    private AdmissionApplicantStatus state = AdmissionApplicantStatus.VALID;

    private String errorMessage;
}
