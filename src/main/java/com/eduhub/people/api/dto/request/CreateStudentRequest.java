package com.eduhub.people.api.dto.request;

import com.eduhub.curriculum.domain.enums.TrainingType;
import com.eduhub.shared.common.TextsNormalizer;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Data;

@Data
public class CreateStudentRequest {
    @NotBlank
    @Size(max = 255)
    private String fullName;

    @jakarta.validation.constraints.Past
    private LocalDate dateOfBirth;

    private String gender;

    @Email
    @Size(max = 255)
    private String email;

    public void setEmail(String email) {
        this.email = TextsNormalizer.normalizeEmail(email);
    }

    @Size(max = 255)
    private String phone;

    @Size(max = 32)
    private String citizenId;

    @NotBlank(message = "CCCD là thông tin bắt buộc")
    @Pattern(regexp = "[0-9]{12}", message = "CCCD phải gồm đúng 12 chữ số")
    public String getCitizenId() {
        return TextsNormalizer.normalizeCitizenId(citizenId);
    }

    @NotNull
    private Long majorId;

    @NotNull
    private Long cohortId;

    @NotNull
    private Long administrativeClassId;

    private TrainingType trainingType = TrainingType.CHINH_QUY;

    @DecimalMin("0.0")
    private BigDecimal entranceScore;

    @NotBlank(message = "Lý do bắt buộc và tối đa 500 ký tự")
    private String reason;

    // Giới hạn lý do tạo sinh viên sau khi cắt khoảng trắng, như giá trị dùng để ghi log.
    @Size(max = 500, message = "Lý do bắt buộc và tối đa 500 ký tự")
    public String getReason() {
        return TextsNormalizer.trimNullableText(reason);
    }
}
