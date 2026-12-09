package com.eduhub.admission.application.service;

import com.eduhub.admission.application.exception.AdmissionApplicantException;
import com.eduhub.admission.application.exception.AdmissionPlanException;
import com.eduhub.admission.domain.enums.AdmissionApplicantStatus;
import com.eduhub.admission.domain.model.*;
import com.eduhub.admission.domain.model.AdmissionApplicant;
import com.eduhub.admission.domain.model.AdmissionPlan;
import com.eduhub.admission.domain.model.AdmissionPlanClass;
import com.eduhub.admission.domain.policy.AdmissionCapacityPolicy;
import com.eduhub.admission.domain.repository.AdmissionPlanClassRepository;
import com.eduhub.people.application.facade.PeopleFacade;
import com.eduhub.people.application.facade.dto.*;
import com.eduhub.people.application.facade.dto.AdmissionClassInfo;
import com.eduhub.people.application.facade.dto.AdmissionClassRequest;
import com.eduhub.shared.common.FieldErrorDetail;
import com.eduhub.shared.exception.ErrorCode;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** Chuẩn bị lớp trong transaction áp dụng kịch bản; chỉ tiêu được tính lại theo số lớp đã chọn. */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class AdmissionClassPreparationService {
    private final AdmissionPlanClassRepository planClassRepository;
    private final PeopleFacade.Admission peopleAdmissionFacade;
    private final AdmissionCapacityPolicy capacityPolicy;

    public List<AdmissionPlanClass> prepareClassesForScenario(
            AdmissionPlan plan, List<AdmissionApplicant> applicants, int classCount) {
        var plannedClasses = planClassRepository.findByPlan_IdOrderByPosition(plan.getId());
        Map<Long, Long> enrolledCountsByClassId = applicants.stream()
                .filter(applicant -> applicant.getState() == AdmissionApplicantStatus.ENROLLED)
                .collect(Collectors.groupingBy(AdmissionApplicant::getAdministrativeClassId, Collectors.counting()));
        var occupiedClasses = plannedClasses.stream()
                .filter(plannedClass -> enrolledCountsByClassId.containsKey(plannedClass.getAdministrativeClassId()))
                .toList();
        if (occupiedClasses.size() != enrolledCountsByClassId.size()) {
            throw new AdmissionPlanException(ErrorCode.ADMISSION_DATA_CHANGED);
        }
        var targetSizes = requireScenarioTargetSizes(plan, occupiedClasses, enrolledCountsByClassId, classCount);

        // Khóa khóa học để tuần tự hóa cấp tên lớp giữa các plan và các lần áp dụng kịch bản cùng phạm vi.
        peopleAdmissionFacade.lockCohort(plan.getCohortId());
        var classesInScope = peopleAdmissionFacade.findClasses(plan.getMajorId(), plan.getCohortId());
        // Giữ nguyên lớp đã có người nhập học; chỉ điều chỉnh phần liên kết của các lớp trống.
        var selectedClasses = retainRequiredPlanClasses(
                plan, plannedClasses, occupiedClasses, enrolledCountsByClassId, targetSizes.size());
        int nextPosition = plannedClasses.stream()
                        .mapToInt(AdmissionPlanClass::getPosition)
                        .max()
                        .orElse(0)
                + 1;

        int nextClassSequence = calculateNextClassSequence(classesInScope);
        // Phần lớp cần mở luôn được tạo mới; danh sách lớp trong scope chỉ dùng để cấp STT không trùng lịch sử.
        createMissingClasses(plan, selectedClasses, targetSizes.size(), nextPosition, nextClassSequence);
        configureSelectedClasses(plan, selectedClasses, enrolledCountsByClassId, targetSizes);
        planClassRepository.saveAll(selectedClasses);
        planClassRepository.flush();
        plan.setSelectedClassCount(selectedClasses.size());
        // TODO(AUDIT_LOG): Ghi kịch bản người dùng chọn, lớp tạo mới và lớp giữ trong plan sau commit;
        // ngoại lệ được chấp nhận lúc xác nhận.
        return selectedClasses;
    }

    private List<Integer> requireScenarioTargetSizes(
            AdmissionPlan plan,
            List<AdmissionPlanClass> occupiedClasses,
            Map<Long, Long> enrolledCountsByClassId,
            int classCount) {
        List<Integer> targetSizes = capacityPolicy.calculateScenarioClassSizes(
                plan.getTotalStudents(),
                occupiedClasses.stream()
                        .map(plannedClass -> enrolledCountsByClassId
                                .get(plannedClass.getAdministrativeClassId())
                                .intValue())
                        .toList(),
                classCount,
                plan.getMinCapacity(),
                plan.getMaxCapacity(),
                plan.getReserveCapacity());
        if (targetSizes.isEmpty())
            throw new AdmissionApplicantException(
                    ErrorCode.VALIDATION_ERROR,
                    List.of(new FieldErrorDetail(
                            "classCount", "Số lớp không thuộc các kịch bản hiện hành của phương án")));
        return targetSizes;
    }

    private List<AdmissionPlanClass> retainRequiredPlanClasses(
            AdmissionPlan plan,
            List<AdmissionPlanClass> plannedClasses,
            List<AdmissionPlanClass> occupiedClasses,
            Map<Long, Long> enrolledCountsByClassId,
            int targetClassCount) {
        List<AdmissionPlanClass> selectedClasses = new ArrayList<>(occupiedClasses);
        for (var plannedClass : plannedClasses) {
            AdmissionClassInfo lockedClass = peopleAdmissionFacade.lockClass(plannedClass.getAdministrativeClassId());
            long enrolledCount = enrolledCountsByClassId.getOrDefault(plannedClass.getAdministrativeClassId(), 0L);
            if (lockedClass.isDeleted()
                    || lockedClass.getCurrentSize() != enrolledCount
                    || !Objects.equals(lockedClass.getMajorId(), plan.getMajorId())
                    || !Objects.equals(lockedClass.getCohortId(), plan.getCohortId())
                    || lockedClass.getMaxCapacity() != plan.getMaxCapacity()
                    || lockedClass.getReserveCapacity() != plan.getReserveCapacity()) {
                throw new AdmissionPlanException(ErrorCode.ADMISSION_DATA_CHANGED);
            }
            if (enrolledCount == 0 && selectedClasses.size() < targetClassCount) selectedClasses.add(plannedClass);
        }
        // Chỉ bỏ liên kết các lớp trống không còn cần; giữ lớp thật và bộ đếm định danh trong People.
        planClassRepository.deleteAll(plannedClasses.stream()
                .filter(plannedClass -> !selectedClasses.contains(plannedClass))
                .toList());
        planClassRepository.flush();
        return selectedClasses;
    }

    private int calculateNextClassSequence(List<AdmissionClassInfo> classesInScope) {
        // Tính cả lớp đã xóa/tên lớp cũ để không cấp lại số thứ tự đã sử dụng.
        int nextClassSequence = classesInScope.stream()
                        .map(AdmissionClassInfo::getClassSequence)
                        .filter(Objects::nonNull)
                        .mapToInt(Integer::intValue)
                        .max()
                        .orElse(0)
                + 1;
        return nextClassSequence;
    }

    private void createMissingClasses(
            AdmissionPlan plan,
            List<AdmissionPlanClass> selectedClasses,
            int targetClassCount,
            int nextPosition,
            int nextClassSequence) {
        while (selectedClasses.size() < targetClassCount) {
            if (nextClassSequence > 99) throw new AdmissionPlanException(ErrorCode.INVALID_STUDENT_CODE_CLASS);
            var createdClass = peopleAdmissionFacade.createClass(AdmissionClassRequest.builder()
                    .majorId(plan.getMajorId())
                    .cohortId(plan.getCohortId())
                    .sequence(nextClassSequence++)
                    .minimum(plan.getMinCapacity())
                    .maximum(plan.getMaxCapacity())
                    .reserve(plan.getReserveCapacity())
                    .build());
            selectedClasses.add(AdmissionPlanClass.builder()
                    .plan(plan)
                    .administrativeClassId(createdClass.getId())
                    .position(nextPosition++)
                    .build());
        }
    }

    private void configureSelectedClasses(
            AdmissionPlan plan,
            List<AdmissionPlanClass> selectedClasses,
            Map<Long, Long> enrolledCountsByClassId,
            List<Integer> targetSizes) {
        for (int classIndex = 0; classIndex < selectedClasses.size(); classIndex++) {
            var plannedClass = selectedClasses.get(classIndex);
            if (!enrolledCountsByClassId.containsKey(plannedClass.getAdministrativeClassId())) {
                peopleAdmissionFacade.configureClass(
                        plannedClass.getAdministrativeClassId(),
                        plan.getMinCapacity(),
                        plan.getMaxCapacity(),
                        plan.getReserveCapacity());
            }
            plannedClass.setTargetSize(targetSizes.get(classIndex));
        }
    }
}
