package com.eduhub.admission.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.eduhub.admission.api.dto.request.ConfirmAdmissionEnrollmentRequest;
import com.eduhub.admission.application.exception.AdmissionEnrollmentException;
import com.eduhub.admission.domain.enums.AdmissionApplicantStatus;
import com.eduhub.admission.domain.enums.AdmissionPlanStatus;
import com.eduhub.admission.domain.model.AdmissionApplicant;
import com.eduhub.admission.domain.model.AdmissionPlan;
import com.eduhub.admission.domain.model.AdmissionPlanClass;
import com.eduhub.admission.domain.repository.AdmissionApplicantRepository;
import com.eduhub.admission.domain.repository.AdmissionPlanClassRepository;
import com.eduhub.admission.domain.repository.AdmissionPlanRepository;
import com.eduhub.people.application.facade.PeopleFacade;
import com.eduhub.people.application.facade.dto.AdmissionClassInfo;
import com.eduhub.shared.exception.ErrorCode;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

class AdmissionConfirmationServiceTest {
    private static final long PLAN_ID = 7L;
    private static final long CLASS_ID = 9L;
    private static final long FIRST_APPLICANT_ID = 11L;
    private static final long SECOND_APPLICANT_ID = 12L;
    private static final long EXPECTED_REVISION = 5L;

    private final AdmissionPlanRepository plans = mock(AdmissionPlanRepository.class);
    private final AdmissionPlanClassRepository planClasses = mock(AdmissionPlanClassRepository.class);
    private final AdmissionApplicantRepository applicants = mock(AdmissionApplicantRepository.class);
    private final PeopleFacade.Admission people = mock(PeopleFacade.Admission.class);
    private final AdmissionApplicantEnrollmentService enrollment = mock(AdmissionApplicantEnrollmentService.class);
    private final AdmissionConfirmationLeaseService confirmationLease = mock(AdmissionConfirmationLeaseService.class);
    private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    private final AdmissionConfirmationService confirmationService = new AdmissionConfirmationService(
            plans,
            planClasses,
            applicants,
            people,
            mock(AdmissionPlanQueryService.class),
            enrollment,
            confirmationLease,
            new TransactionTemplate(transactionManager),
            Clock.systemUTC());

    private final AdmissionPlan plan = AdmissionPlan.builder()
            .majorId(2L)
            .cohortId(3L)
            .minCapacity(1)
            .maxCapacity(2)
            .state(AdmissionPlanStatus.PREVIEWED)
            .revision(EXPECTED_REVISION)
            .build();
    private final AdmissionApplicant firstApplicant = createApplicant(FIRST_APPLICANT_ID, "HS01");
    private final AdmissionApplicant secondApplicant = createApplicant(SECOND_APPLICANT_ID, "HS02");
    private final ConfirmAdmissionEnrollmentRequest request =
            new ConfirmAdmissionEnrollmentRequest(EXPECTED_REVISION, false, false, null);

    @BeforeEach
    void preparePlanForConfirmation() {
        plan.setId(PLAN_ID);
        when(transactionManager.getTransaction(any())).thenAnswer(invocation -> new SimpleTransactionStatus());
        when(plans.findForUpdate(PLAN_ID)).thenReturn(Optional.of(plan));
        when(applicants.findByPlan_IdAndDeletedFalseOrderByRowNumber(PLAN_ID))
                .thenReturn(List.of(secondApplicant, firstApplicant));
        when(planClasses.findByPlan_IdOrderByPosition(PLAN_ID))
                .thenReturn(List.of(AdmissionPlanClass.builder()
                        .administrativeClassId(CLASS_ID)
                        .position(1)
                        .build()));
        when(people.lockClass(CLASS_ID))
                .thenReturn(AdmissionClassInfo.builder()
                        .id(CLASS_ID)
                        .majorId(plan.getMajorId())
                        .cohortId(plan.getCohortId())
                        .maxCapacity(plan.getMaxCapacity())
                        .build());
    }

    @Test
    void recordsFailureInSeparateTransactionBeforeContinuingEnrollment() {
        when(confirmationLease.requireActiveConfirmation(eq(PLAN_ID), anyString()))
                .thenReturn(plan);
        when(applicants.findByIdAndDeletedFalse(FIRST_APPLICANT_ID)).thenReturn(Optional.of(firstApplicant));
        doThrow(new AdmissionEnrollmentException(ErrorCode.ADMISSION_APPLICATION_CONFLICT))
                .when(enrollment)
                .enroll(eq(PLAN_ID), anyString(), eq(FIRST_APPLICANT_ID));
        doAnswer(invocation -> {
                    secondApplicant.setState(AdmissionApplicantStatus.ENROLLED);
                    return null;
                })
                .when(enrollment)
                .enroll(eq(PLAN_ID), anyString(), eq(SECOND_APPLICANT_ID));

        var response = confirmationService.confirmEnrollment(PLAN_ID, request);

        var token = ArgumentCaptor.forClass(String.class);
        var calls = inOrder(transactionManager, enrollment, confirmationLease);
        calls.verify(transactionManager).commit(any());
        calls.verify(enrollment).enroll(eq(PLAN_ID), token.capture(), eq(FIRST_APPLICANT_ID));
        calls.verify(transactionManager).rollback(any());
        calls.verify(confirmationLease).requireActiveConfirmation(PLAN_ID, token.getValue());
        calls.verify(confirmationLease).extendConfirmationLease(plan);
        calls.verify(transactionManager).commit(any());
        calls.verify(enrollment).enroll(PLAN_ID, token.getValue(), SECOND_APPLICANT_ID);
        calls.verify(transactionManager).commit(any());
        calls.verify(confirmationLease).requireActiveConfirmation(plan, token.getValue());
        calls.verify(transactionManager).commit(any());
        assertThat(firstApplicant.getState()).isEqualTo(AdmissionApplicantStatus.FAILED);
        assertThat(firstApplicant.getErrorMessage()).isEqualTo(ErrorCode.ADMISSION_APPLICATION_CONFLICT.name());
        assertThat(response.enrolled()).isEqualTo(1);
        assertThat(response.failed()).isEqualTo(1);
        assertThat(response.state()).isEqualTo(AdmissionPlanStatus.PARTIALLY_CONFIRMED.name());
        assertThat(plan.getConfirmationToken()).isNull();
    }

    @Test
    void stopsBatchWithoutRecordingApplicantFailureWhenConfirmationBecomesInvalid() {
        var invalidState = new AdmissionEnrollmentException(ErrorCode.ADMISSION_INVALID_STATE);
        doThrow(invalidState).when(enrollment).enroll(eq(PLAN_ID), anyString(), eq(FIRST_APPLICANT_ID));

        assertThatThrownBy(() -> confirmationService.confirmEnrollment(PLAN_ID, request))
                .isSameAs(invalidState);

        verify(transactionManager).commit(any());
        verify(transactionManager).rollback(any());
        verify(enrollment, never()).enroll(eq(PLAN_ID), anyString(), eq(SECOND_APPLICANT_ID));
        verify(applicants, never()).findByIdAndDeletedFalse(anyLong());
        verify(plans).findForUpdate(PLAN_ID);
        assertThat(firstApplicant.getState()).isEqualTo(AdmissionApplicantStatus.VALID);
    }

    private AdmissionApplicant createApplicant(long applicantId, String applicationCode) {
        var applicant = AdmissionApplicant.builder()
                .plan(plan)
                .administrativeClassId(CLASS_ID)
                .applicationCode(applicationCode)
                .fullName("Nguyễn Văn An")
                .build();
        applicant.setId(applicantId);
        return applicant;
    }
}
