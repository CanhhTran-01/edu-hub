package com.eduhub.admission.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.eduhub.admission.api.dto.request.ApplyAdmissionScenarioRequest;
import com.eduhub.admission.application.exception.AdmissionPlanException;
import com.eduhub.admission.domain.enums.*;
import com.eduhub.admission.domain.enums.AdmissionApplicantStatus;
import com.eduhub.admission.domain.enums.AdmissionPlanStatus;
import com.eduhub.admission.domain.model.*;
import com.eduhub.admission.domain.model.AdmissionApplicant;
import com.eduhub.admission.domain.model.AdmissionPlan;
import com.eduhub.admission.domain.model.AdmissionPlanClass;
import com.eduhub.admission.domain.policy.*;
import com.eduhub.admission.domain.policy.AdmissionPlanPolicy;
import com.eduhub.admission.domain.policy.SerpentineClassAllocator;
import com.eduhub.admission.domain.repository.*;
import com.eduhub.admission.domain.repository.AdmissionApplicantRepository;
import com.eduhub.admission.domain.repository.AdmissionPlanClassRepository;
import com.eduhub.shared.exception.ErrorCode;
import com.eduhub.shared.systemconfig.SystemConfigTestData;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class AdmissionAllocationServiceTest {
    private final AdmissionClassPreparationService preparationService = mock(AdmissionClassPreparationService.class);
    private final AdmissionPlanLockService lockService = mock(AdmissionPlanLockService.class);
    private final AdmissionPlanClassRepository planClassRepository = mock(AdmissionPlanClassRepository.class);
    private final AdmissionApplicantRepository applicantRepository = mock(AdmissionApplicantRepository.class);
    private final AdmissionPlanQueryService queryService = mock(AdmissionPlanQueryService.class);
    private final AdmissionAllocationService service = new AdmissionAllocationService(
            lockService,
            preparationService,
            planClassRepository,
            applicantRepository,
            new SerpentineClassAllocator(),
            queryService,
            SystemConfigTestData.configuredService());

    @Test
    void allocatesOnlyPendingApplicantsAndPreservesEnrolledClassAndStudentIds() {
        var plan = preparePlan(2);
        var enrolled = applicant(AdmissionApplicantStatus.ENROLLED);
        enrolled.setAdministrativeClassId(10L);
        enrolled.setStudentId(31L);
        var failed = applicant(AdmissionApplicantStatus.FAILED);
        var invalid = applicant(AdmissionApplicantStatus.INVALID);
        var applicants = new ArrayList<>(List.of(enrolled, failed, invalid));
        when(applicantRepository.findByPlan_IdAndDeletedFalseOrderByRowNumber(7L))
                .thenReturn(applicants);
        when(preparationService.prepareClassesForScenario(plan, applicants, 2))
                .thenReturn(List.of(
                        AdmissionPlanClass.builder()
                                .administrativeClassId(10L)
                                .targetSize(1)
                                .build(),
                        AdmissionPlanClass.builder()
                                .administrativeClassId(20L)
                                .targetSize(1)
                                .build()));

        service.applyScenario(7L, new ApplyAdmissionScenarioRequest(5L, 2));

        assertThat(enrolled.getAdministrativeClassId()).isEqualTo(10L);
        assertThat(enrolled.getStudentId()).isEqualTo(31L);
        assertThat(enrolled.getState()).isEqualTo(AdmissionApplicantStatus.ENROLLED);
        assertThat(failed.getAdministrativeClassId()).isEqualTo(20L);
        assertThat(invalid.getAdministrativeClassId()).isNull();
        assertThat(plan.getTotalStudents()).isEqualTo(2);
        assertThat(plan.getState()).isEqualTo(AdmissionPlanStatus.PREVIEWED);
        assertThat(plan.getRevision()).isEqualTo(6);
    }

    @Test
    void invalidatesTheSelectionWithoutCreatingClassesOrAllocatingApplicants() {
        var plan = preparePlan(1);
        plan.setState(AdmissionPlanStatus.PREVIEWED);
        plan.setSelectedClassCount(1);
        var applicant = applicant(AdmissionApplicantStatus.VALID);
        applicant.setAdministrativeClassId(10L);
        var unusedClass = AdmissionPlanClass.builder()
                .administrativeClassId(10L)
                .targetSize(1)
                .build();
        when(planClassRepository.findByPlan_IdOrderByPosition(7L)).thenReturn(List.of(unusedClass));

        service.invalidateScenarioSelection(plan, List.of(applicant));

        assertThat(plan.getState()).isEqualTo(AdmissionPlanStatus.DRAFT);
        assertThat(plan.getTotalStudents()).isEqualTo(1);
        assertThat(plan.getSelectedClassCount()).isNull();
        assertThat(plan.getRevision()).isEqualTo(5);
        assertThat(applicant.getAdministrativeClassId()).isNull();
        assertThat(AdmissionPlanPolicy.findConfirmationBlockReasons(plan, List.of(applicant), List.of()))
                .isNotEmpty();
        verify(planClassRepository).deleteAll(List.of(unusedClass));
        verifyNoInteractions(preparationService);
    }

    @Test
    void marksAPlanWithOnlyEnrolledApplicantsCompleteWithoutCreatingClasses() {
        var plan = preparePlan(1);
        var enrolled = applicant(AdmissionApplicantStatus.ENROLLED);
        enrolled.setAdministrativeClassId(10L);
        when(planClassRepository.findByPlan_IdOrderByPosition(7L))
                .thenReturn(List.of(AdmissionPlanClass.builder()
                        .administrativeClassId(10L)
                        .targetSize(1)
                        .build()));
        service.invalidateScenarioSelection(plan, List.of(enrolled));
        assertThat(plan.getState()).isEqualTo(AdmissionPlanStatus.CONFIRMED);
        assertThat(plan.getTotalStudents()).isEqualTo(1);
        assertThat(enrolled.getAdministrativeClassId()).isEqualTo(10L);
        verifyNoInteractions(preparationService);
    }

    @Test
    void balancesAPopulationWithinThePreparedTargets() {
        var plan = preparePlan(83);
        List<AdmissionApplicant> applicants = IntStream.range(0, 83)
                .mapToObj(index -> {
                    var applicant = applicant(AdmissionApplicantStatus.VALID);
                    applicant.setFullName("Thí sinh " + index);
                    return applicant;
                })
                .toList();
        when(applicantRepository.findByPlan_IdAndDeletedFalseOrderByRowNumber(7L))
                .thenReturn(applicants);
        when(preparationService.prepareClassesForScenario(plan, applicants, 2))
                .thenReturn(List.of(
                        AdmissionPlanClass.builder()
                                .administrativeClassId(10L)
                                .targetSize(42)
                                .build(),
                        AdmissionPlanClass.builder()
                                .administrativeClassId(20L)
                                .targetSize(41)
                                .build()));
        service.applyScenario(7L, new ApplyAdmissionScenarioRequest(5L, 2));
        assertThat(applicants.stream()
                        .filter(applicant -> applicant.getAdministrativeClassId() == 10L)
                        .count())
                .isEqualTo(42);
        assertThat(applicants.stream()
                        .filter(applicant -> applicant.getAdministrativeClassId() == 20L)
                        .count())
                .isEqualTo(41);
        assertThat(plan.getTotalStudents()).isEqualTo(83);
        assertThat(plan.getState()).isEqualTo(AdmissionPlanStatus.PREVIEWED);
        assertThat(plan.getRevision()).isEqualTo(6);
        verify(applicantRepository).flush();
        verify(queryService).buildPlanResponse(plan);
    }

    @Test
    void preservesEnrolledLinksAndClearsOnlyPendingAssignmentsWhenInputChanges() {
        var plan = preparePlan(2);
        plan.setSelectedClassCount(2);
        plan.setState(AdmissionPlanStatus.PARTIALLY_CONFIRMED);
        var enrolled = applicant(AdmissionApplicantStatus.ENROLLED);
        enrolled.setAdministrativeClassId(10L);
        enrolled.setStudentId(31L);
        var pending = applicant(AdmissionApplicantStatus.FAILED);
        pending.setAdministrativeClassId(20L);
        var occupiedClass = AdmissionPlanClass.builder()
                .administrativeClassId(10L)
                .targetSize(40)
                .build();
        var emptyClass = AdmissionPlanClass.builder()
                .administrativeClassId(20L)
                .targetSize(40)
                .build();
        when(planClassRepository.findByPlan_IdOrderByPosition(7L)).thenReturn(List.of(occupiedClass, emptyClass));

        service.invalidateScenarioSelection(plan, List.of(enrolled, pending));

        assertThat(plan.getSelectedClassCount()).isNull();
        assertThat(plan.getState()).isEqualTo(AdmissionPlanStatus.DRAFT);
        assertThat(occupiedClass.getTargetSize()).isEqualTo(1);
        assertThat(enrolled.getAdministrativeClassId()).isEqualTo(10L);
        assertThat(enrolled.getStudentId()).isEqualTo(31L);
        assertThat(pending.getAdministrativeClassId()).isNull();
        assertThat(pending.getState()).isEqualTo(AdmissionApplicantStatus.FAILED);
        verify(planClassRepository).deleteAll(List.of(emptyClass));
        verifyNoInteractions(preparationService);
    }

    @Test
    void rejectsAStaleSelectionBeforeLoadingApplicantsOrPreparingClasses() {
        when(lockService.lockPlanAtRevision(7L, 4))
                .thenThrow(new AdmissionPlanException(ErrorCode.ADMISSION_STALE_PLAN));
        assertThatThrownBy(() -> service.applyScenario(7L, new ApplyAdmissionScenarioRequest(4L, 2)))
                .isInstanceOfSatisfying(AdmissionPlanException.class, exception -> assertThat(exception.getErrorCode())
                        .isEqualTo(ErrorCode.ADMISSION_STALE_PLAN));
        verifyNoInteractions(applicantRepository, preparationService, planClassRepository, queryService);
    }

    @ParameterizedTest
    @EnumSource(
            value = AdmissionPlanStatus.class,
            names = {"CONFIRMING", "CONFIRMED"})
    void rejectsSelectionInAFinishedOrRunningConfirmation(AdmissionPlanStatus state) {
        var plan = preparePlan(1);
        plan.setState(state);
        assertThatThrownBy(() -> service.applyScenario(7L, new ApplyAdmissionScenarioRequest(5L, 1)))
                .isInstanceOfSatisfying(AdmissionPlanException.class, exception -> assertThat(exception.getErrorCode())
                        .isEqualTo(ErrorCode.ADMISSION_INVALID_STATE));
        verifyNoInteractions(applicantRepository, preparationService, queryService);
    }

    @Test
    void rejectsSelectionWithoutPendingApplicantsAndPopulationChangesBeforePreparingClasses() {
        var plan = preparePlan(2);
        when(applicantRepository.findByPlan_IdAndDeletedFalseOrderByRowNumber(7L))
                .thenReturn(List.of(applicant(AdmissionApplicantStatus.INVALID)));
        assertThatThrownBy(() -> service.applyScenario(7L, new ApplyAdmissionScenarioRequest(5L, 1)))
                .isInstanceOfSatisfying(AdmissionPlanException.class, exception -> assertThat(exception.getErrorCode())
                        .isEqualTo(ErrorCode.ADMISSION_INVALID_STATE));
        when(applicantRepository.findByPlan_IdAndDeletedFalseOrderByRowNumber(7L))
                .thenReturn(List.of(applicant(AdmissionApplicantStatus.VALID)));
        assertThatThrownBy(() -> service.applyScenario(7L, new ApplyAdmissionScenarioRequest(5L, 1)))
                .isInstanceOfSatisfying(AdmissionPlanException.class, exception -> assertThat(exception.getErrorCode())
                        .isEqualTo(ErrorCode.ADMISSION_DATA_CHANGED));
        assertThat(plan.getRevision()).isEqualTo(5);
        verifyNoInteractions(preparationService, queryService);
    }

    private AdmissionPlan preparePlan(int totalStudents) {
        var plan =
                AdmissionPlan.builder().revision(5).totalStudents(totalStudents).build();
        plan.setId(7L);
        when(lockService.lockPlanAtRevision(7L, 5)).thenReturn(plan);
        return plan;
    }

    private AdmissionApplicant applicant(AdmissionApplicantStatus state) {
        return AdmissionApplicant.builder()
                .state(state)
                .fullName("Nguyễn Văn An")
                .entranceScore(new BigDecimal("25.00"))
                .build();
    }
}
