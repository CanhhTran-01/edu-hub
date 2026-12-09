package com.eduhub.academic.api.dto.request;

import com.eduhub.academic.api.serialization.GpaSimulationRequestDeserializer;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import lombok.Builder;
import tools.jackson.databind.annotation.JsonDeserialize;

/** Chỉ gửi giả định cho lượt chưa có kết quả; dữ liệu thật và danh tính luôn được BE tải lại. */
@Builder
@JsonDeserialize(using = GpaSimulationRequestDeserializer.class)
public record GpaSimulationRequest(
        @NotNull(message = "Phải dùng snapshotRef từ snapshot vừa tải.")
                @Pattern(regexp = "[0-9a-f]{64}", message = "Phải dùng snapshotRef từ snapshot vừa tải.")
                String snapshotRef,
        @NotNull(message = "Danh sách giả định không hợp lệ.")
                @Size(max = MAXIMUM_ASSUMPTIONS, message = "Danh sách giả định không hợp lệ.")
                List<@NotNull(message = "Dữ liệu mô phỏng không hợp lệ.") @Valid CourseAssumptionRequest> assumptions) {
    public static final int MAXIMUM_ASSUMPTIONS = 1000;

    public record CourseAssumptionRequest(
            @NotNull(message = "Dữ liệu mô phỏng không hợp lệ.") @Positive(message = "Dữ liệu mô phỏng không hợp lệ.")
                    Long enrollmentId,
            @NotNull(message = "Dữ liệu mô phỏng không hợp lệ.")
                    @DecimalMin(value = "0", message = "Dữ liệu mô phỏng không hợp lệ.")
                    @DecimalMax(value = "4", message = "Dữ liệu mô phỏng không hợp lệ.")
                    @Digits(integer = 1, fraction = 2, message = "Dữ liệu mô phỏng không hợp lệ.")
                    BigDecimal grade4) {

        public CourseAssumptionRequest {
            // Tính số lẻ có nghĩa để điểm 3,500 vẫn tương đương 3,5 trên mọi đường gọi.
            if (grade4 != null) grade4 = grade4.stripTrailingZeros();
        }
    }
}
