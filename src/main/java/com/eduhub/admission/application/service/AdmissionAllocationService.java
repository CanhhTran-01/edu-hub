package com.eduhub.admission.application.service;

import com.eduhub.admission.api.dto.request.AdjustAdmissionAssignmentsRequest;
import com.eduhub.admission.api.dto.request.AdmissionAssignmentRequest;
import com.eduhub.admission.api.dto.request.ApplyAdmissionScenarioRequest;
import com.eduhub.admission.api.dto.response.AdmissionPlanResponse;
import com.eduhub.admission.application.exception.AdmissionPlanException;
import com.eduhub.admission.domain.enums.AdmissionApplicantStatus;
import com.eduhub.admission.domain.enums.AdmissionPlanStatus;
import com.eduhub.admission.domain.model.AdmissionApplicant;
import com.eduhub.admission.domain.model.AdmissionPlan;
import com.eduhub.admission.domain.model.AdmissionPlanClass;
import com.eduhub.admission.domain.policy.AdmissionPlanPolicy;
import com.eduhub.admission.domain.policy.SerpentineClassAllocator;
import com.eduhub.admission.domain.repository.AdmissionApplicantRepository;
import com.eduhub.admission.domain.repository.AdmissionPlanClassRepository;
import com.eduhub.shared.exception.*;
import com.eduhub.shared.exception.ErrorCode;
import com.eduhub.shared.systemconfig.application.service.SystemConfigService;
import com.eduhub.shared.systemconfig.domain.enums.SystemConfigKey;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class AdmissionAllocationService {
    private final AdmissionPlanLockService planLockService;
    private final AdmissionClassPreparationService classPreparationService;
    private final AdmissionPlanClassRepository planClassRepository;
    private final AdmissionApplicantRepository applicantRepository;

    private final SerpentineClassAllocator classAllocator;
    private final AdmissionPlanQueryService planQueryService;
    private final SystemConfigService systemConfigService;

    /**
     * Bỏ lựa chọn và phân bổ cũ khi đầu vào thay đổi, cùng transaction upload/sửa/bỏ hồ sơ.
     * Giữ lớp của ENROLLED, không tạo lớp hoặc tự tăng revision; người dùng cần chọn lại kịch bản.
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void invalidateScenarioSelection(AdmissionPlan plan, List<AdmissionApplicant> allApplicants) {
        var pendingApplicants = allApplicants.stream()
                .filter(AdmissionApplicant::isPendingEnrollment)
                .toList();
        var enrolledApplicants = allApplicants.stream()
                .filter(applicant -> applicant.getState() == AdmissionApplicantStatus.ENROLLED)
                .toList();
        var enrolledCountsByClassId = enrolledApplicants.stream()
                .collect(Collectors.groupingBy(AdmissionApplicant::getAdministrativeClassId, Collectors.counting()));
        var plannedClasses = planClassRepository.findByPlan_IdOrderByPosition(plan.getId());
        if (plannedClasses.stream()
                        .filter(plannedClass ->
                                enrolledCountsByClassId.containsKey(plannedClass.getAdministrativeClassId()))
                        .count()
                != enrolledCountsByClassId.size()) throw new AdmissionPlanException(ErrorCode.ADMISSION_DATA_CHANGED);
        plan.setTotalStudents(pendingApplicants.size() + enrolledApplicants.size());
        allApplicants.stream()
                .filter(applicant -> applicant.getState() != AdmissionApplicantStatus.ENROLLED)
                .forEach(applicant -> applicant.setAdministrativeClassId(null));
        // Chỉ bỏ liên kết lớp chưa có người nhập học; lớp thật và bộ đếm cấp tên vẫn thuộc People.
        planClassRepository.deleteAll(plannedClasses.stream()
                .filter(plannedClass -> !enrolledCountsByClassId.containsKey(plannedClass.getAdministrativeClassId()))
                .toList());
        for (var plannedClass : plannedClasses) {
            var enrolledCount = enrolledCountsByClassId.get(plannedClass.getAdministrativeClassId());
            if (enrolledCount != null) plannedClass.setTargetSize(enrolledCount.intValue());
        }
        plan.setSelectedClassCount(
                pendingApplicants.isEmpty() && !enrolledApplicants.isEmpty() ? enrolledCountsByClassId.size() : null);
        plan.setState(
                pendingApplicants.isEmpty() && !enrolledApplicants.isEmpty()
                        ? AdmissionPlanStatus.CONFIRMED
                        : AdmissionPlanStatus.DRAFT);
    }

    /** Áp dụng lựa chọn ở revision hiện hành rồi phân phần chờ; Student/User chỉ được ghi lúc xác nhận. */
    @Transactional
    public AdmissionPlanResponse applyScenario(Long planId, ApplyAdmissionScenarioRequest request) {
        var plan = planLockService.lockPlanAtRevision(planId, request.getExpectedRevision());
        if (plan.getState() != AdmissionPlanStatus.DRAFT
                && plan.getState() != AdmissionPlanStatus.CLASSES_READY
                && plan.getState() != AdmissionPlanStatus.PREVIEWED
                && plan.getState() != AdmissionPlanStatus.PARTIALLY_CONFIRMED)
            throw new AdmissionPlanException(ErrorCode.ADMISSION_INVALID_STATE);
        var allApplicants = applicantRepository.findByPlan_IdAndDeletedFalseOrderByRowNumber(planId);
        var pendingApplicants = allApplicants.stream()
                .filter(AdmissionApplicant::isPendingEnrollment)
                .toList();
        var enrolledApplicants = allApplicants.stream()
                .filter(applicant -> applicant.getState() == AdmissionApplicantStatus.ENROLLED)
                .toList();
        if (pendingApplicants.isEmpty()) throw new AdmissionPlanException(ErrorCode.ADMISSION_INVALID_STATE);
        if (pendingApplicants.size() + enrolledApplicants.size() != plan.getTotalStudents())
            throw new AdmissionPlanException(ErrorCode.ADMISSION_DATA_CHANGED);
        // chuẩn bị dữ liệu: Các “chỗ lớp” của kế hoạch, toàn bộ thí sinh, thí sinh đang chờ, thí sinh đã phân bổ
        var plannedClasses =
                classPreparationService.prepareClassesForScenario(plan, allApplicants, request.getClassCount());
        var remainingClassCapacities = calculateRemainingClassCapacities(plannedClasses, enrolledApplicants);
        // Phân bổ và chuyển trạng thái
        int maximumSameName = systemConfigService.getSnapshot().getInteger(SystemConfigKey.ADMISSION_MAXIMUM_SAME_NAME);
        classAllocator.allocateByScore(
                pendingApplicants, remainingClassCapacities, enrolledApplicants, maximumSameName);
        plan.setState(AdmissionPlanStatus.PREVIEWED);
        AdmissionPlanPolicy.incrementRevision(plan);
        applicantRepository.flush();
        // Cảnh báo dự phòng/dưới tối thiểu chỉ được chấp nhận bằng request xác nhận của Admin.
        // TODO(AUDIT_LOG): Ghi người chọn, số lớp và phân bổ theo kịch bản sau khi transaction commit.
        return planQueryService.buildPlanResponse(plan);
    }

    private List<AdmissionPlanClass> calculateRemainingClassCapacities(
            List<AdmissionPlanClass> plannedClasses, List<AdmissionApplicant> enrolledApplicants) {
        List<AdmissionPlanClass> remainingClassCapacities = new ArrayList<>();
        for (AdmissionPlanClass plannedClass : plannedClasses) {
            long enrolledCount = enrolledApplicants.stream()
                    .filter(applicant -> Objects.equals(
                            applicant.getAdministrativeClassId(), plannedClass.getAdministrativeClassId()))
                    .count();
            // Chỉ phân vào số chỗ còn lại; không chuyển lớp những người đã nhập học thành công.
            remainingClassCapacities.add(AdmissionPlanClass.builder()
                    .administrativeClassId(plannedClass.getAdministrativeClassId())
                    .targetSize(plannedClass.getTargetSize() - (int) enrolledCount)
                    .build());
        }
        return remainingClassCapacities;
    }

    @Transactional
    public AdmissionPlanResponse adjustAssignments(Long planId, AdjustAdmissionAssignmentsRequest request) {

        AdmissionPlan plan = planLockService.lockPlanAtRevision(planId, request.expectedRevision());

        if (plan.getState() != AdmissionPlanStatus.PREVIEWED
                && plan.getState() != AdmissionPlanStatus.PARTIALLY_CONFIRMED) {
            throw new AdmissionPlanException(ErrorCode.ADMISSION_INVALID_STATE);
        }

        List<AdmissionPlanClass> plannedClasses = planClassRepository.findByPlan_IdOrderByPosition(planId);
        List<AdmissionApplicant> planApplicants =
                applicantRepository.findByPlan_IdAndDeletedFalseOrderByRowNumber(planId);
        int adjustedApplicantCount = applyRequestedAssignments(request.assignments(), planApplicants, plannedClasses);
        validateAdjustedClassCapacities(plan, planApplicants, plannedClasses);

        AdmissionPlanPolicy.incrementRevision(plan);

        // TODO(AUDIT_LOG): Ghi người điều chỉnh, lớp trước/sau của từng hồ sơ khi transaction đã commit.
        log.info("Adjusted admission assignment: planId={}, moved={}", planId, adjustedApplicantCount);

        return planQueryService.buildPlanResponse(plan);
    }

    private int applyRequestedAssignments(
            List<AdmissionAssignmentRequest> assignments,
            List<AdmissionApplicant> planApplicants,
            List<AdmissionPlanClass> plannedClasses) {
        Set<Long> adjustedApplicantIds = new HashSet<>();

        for (AdmissionAssignmentRequest assignment : assignments) {
            // Chống chuyển trùng một người
            if (!adjustedApplicantIds.add(assignment.applicantId()))
                throw new AdmissionPlanException(ErrorCode.VALIDATION_ERROR);

            // Tìm thí sinh đang chờ
            AdmissionApplicant applicant = planApplicants.stream()
                    .filter(candidate ->
                            candidate.getId().equals(assignment.applicantId()) && candidate.isPendingEnrollment())
                    .findFirst()
                    .orElseThrow(() -> new AdmissionPlanException(ErrorCode.VALIDATION_ERROR));

            // Tìm lớp đích, chỉ trong các lớp của plan
            Long targetClassId = plannedClasses.stream()
                    .map(AdmissionPlanClass::getAdministrativeClassId)
                    .filter(candidate -> candidate.equals(assignment.classId()))
                    .findFirst()
                    .orElseThrow(() -> new AdmissionPlanException(ErrorCode.ADMISSION_CLASS_UNAVAILABLE));

            // Gán lớp mới ***
            applicant.setAdministrativeClassId(targetClassId);
        }
        return adjustedApplicantIds.size();
    }

    private void validateAdjustedClassCapacities(
            AdmissionPlan plan, List<AdmissionApplicant> planApplicants, List<AdmissionPlanClass> plannedClasses) {
        // Kiểm tra sức chứa sau khi chuyển
        for (AdmissionPlanClass plannedClass : plannedClasses) {
            // rows.stream() trên bộ nhớ Java, không query DB, nên không cần flush khi gán lớp mới (chỗ đánh ***)
            long projectedClassSize = planApplicants.stream()
                    .filter(AdmissionApplicant::isIncludedInPlan)
                    .filter(applicant -> applicant.getAdministrativeClassId() != null
                            && applicant.getAdministrativeClassId().equals(plannedClass.getAdministrativeClassId()))
                    .count();

            if (projectedClassSize > plan.getMaxCapacity() + plan.getReserveCapacity()) {
                throw new AdmissionPlanException(ErrorCode.CLASS_CAPACITY_EXCEEDED);
            }
        }
    }
}
