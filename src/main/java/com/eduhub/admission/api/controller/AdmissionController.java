package com.eduhub.admission.api.controller;

import com.eduhub.admission.api.dto.request.*;
import com.eduhub.admission.api.dto.request.ApplyAdmissionScenarioRequest;
import com.eduhub.admission.api.dto.request.ConfirmAdmissionEnrollmentRequest;
import com.eduhub.admission.api.dto.request.CreateAdmissionPlanFromFileRequest;
import com.eduhub.admission.api.dto.response.*;
import com.eduhub.admission.api.dto.response.AdmissionCapacityResponse;
import com.eduhub.admission.api.dto.response.AdmissionConfirmationResponse;
import com.eduhub.admission.api.dto.response.AdmissionPlanLookupResponse;
import com.eduhub.admission.api.dto.response.AdmissionPlanResponse;
import com.eduhub.admission.application.exception.AdmissionApplicantException;
import com.eduhub.admission.application.service.*;
import com.eduhub.admission.application.service.AdmissionAllocationService;
import com.eduhub.admission.application.service.AdmissionConfirmationService;
import com.eduhub.admission.application.service.AdmissionPlanningService;
import com.eduhub.shared.common.*;
import com.eduhub.shared.common.ApiResponse;
import com.eduhub.shared.common.ApiResponseFactory;
import com.eduhub.shared.common.FieldErrorDetail;
import com.eduhub.shared.exception.ErrorCode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** Các endpoint được xếp theo thứ tự thực hiện luồng nhập học từ file. */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AdmissionController {
    private final ApiResponseFactory apiResponseFactory;
    private final AdmissionPlanningService planningService;
    private final AdmissionAllocationService allocationService;
    private final AdmissionConfirmationService confirmationService;

    // Cấu hình mặc định được đọc từ SystemConfigService dùng chung trong shared.
    // 1. FE chỉ hiển thị ba thông số; plan đã tồn tại hiển thị capacity đã chốt trong response của chính plan.
    @GetMapping("/student-admissions/configuration")
    public ApiResponse<AdmissionCapacityResponse> getDefaultCapacityConfiguration() {
        return apiResponseFactory.success(planningService.getDefaultCapacityConfiguration());
    }

    // 2. Chọn ngành và khóa, sau đó tải mẫu XLSX để nhập danh sách đúng phạm vi.
    // FE lấy dropdown từ GET /api/v1/majors và /api/v1/cohorts; mẫu chốt cả mã ngành và mã khóa đã chọn.
    @GetMapping("/student-admissions/template")
    public ResponseEntity<byte[]> downloadImportTemplate(@RequestParam Long majorId, @RequestParam Long cohortId) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=admission-template.xlsx")
                .contentType(
                        MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(planningService.generateImportTemplate(majorId, cohortId));
    }

    // 3. Mở màn bằng ngành–khóa: plan=null hiển thị upload ban đầu; đã có plan thì tiếp tục trạng thái đã lưu.
    // GET không tự tạo plan và không chạy lại phân bổ khi xem các khóa cũ.
    @GetMapping("/student-admissions/plans/by-scope")
    public ApiResponse<AdmissionPlanLookupResponse> findPlanByScope(
            @RequestParam @Positive Long majorId, @RequestParam @Positive Long cohortId) {
        return apiResponseFactory.success(planningService.findPlanByScope(majorId, cohortId));
    }

    // 4. Upload lần đầu: BE chốt SystemConfig, đọc/đối chiếu file rồi trả plan và các kịch bản để chọn.
    // Bước này chỉ lưu plan và hồ sơ chờ; lớp chỉ được chuẩn bị sau khi người dùng chọn kịch bản.
    @PostMapping(value = "/student-admissions/plans/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<AdmissionPlanResponse> createPlanFromFile(
            @RequestParam Long majorId,
            @RequestParam Long cohortId,
            @RequestParam MultipartFile file,
            @RequestParam Map<String, String> formParameters) {
        var unsupportedFields = formParameters.keySet().stream()
                .filter(field -> !Set.of("majorId", "cohortId", "file").contains(field))
                .map(field -> new FieldErrorDetail(field, "Upload ban đầu chỉ nhận majorId, cohortId và file"))
                .toList();
        if (!unsupportedFields.isEmpty())
            throw new AdmissionApplicantException(ErrorCode.VALIDATION_ERROR, unsupportedFields);
        return apiResponseFactory.success(
                planningService.createPlanFromFile(new CreateAdmissionPlanFromFileRequest(majorId, cohortId, file)));
    }

    // 5. Người dùng chọn số lớp từ scenarios; BE tính lại chỉ tiêu, chuẩn bị lớp và trả bản phân bổ để xem trước.
    // Revision bảo vệ lựa chọn; nhãn recommended không tự trở thành kịch bản được áp dụng.
    @PostMapping("/student-admissions/plans/{id}/scenario")
    public ApiResponse<AdmissionPlanResponse> applyScenario(
            @PathVariable("id") @Positive Long planId, @Valid @RequestBody ApplyAdmissionScenarioRequest request) {
        return apiResponseFactory.success(allocationService.applyScenario(planId, request));
    }

    // 6. Chốt nhập học: tạo/dùng lại sinh viên, tài khoản và thông báo theo từng hồ sơ; có thể thành công một phần.
    // FE chấp nhận tường minh dự phòng/dưới tối thiểu; không tự bật các cờ theo cảnh báo.
    // Kết quả trả planId để mở tab tiến trình mail; phần lỗi nhập học vẫn hiển thị tại tab gốc.
    @PostMapping("/student-admissions/plans/{id}/confirm")
    public ApiResponse<AdmissionConfirmationResponse> confirmEnrollment(
            @PathVariable("id") Long planId, @Valid @RequestBody ConfirmAdmissionEnrollmentRequest request) {
        return apiResponseFactory.success(confirmationService.confirmEnrollment(planId, request));
    }
}
