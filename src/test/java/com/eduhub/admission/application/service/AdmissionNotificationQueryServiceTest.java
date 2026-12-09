package com.eduhub.admission.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.eduhub.admission.application.exception.AdmissionPlanException;
import com.eduhub.admission.domain.enums.AdmissionPlanStatus;
import com.eduhub.admission.domain.model.AdmissionPlan;
import com.eduhub.admission.domain.repository.*;
import com.eduhub.admission.domain.repository.AdmissionPlanRepository;
import com.eduhub.admission.domain.repository.StudentAdmissionRepository;
import com.eduhub.notification.api.dto.request.SearchAdmissionNotificationsRequest;
import com.eduhub.notification.application.facade.NotificationFacade;
import com.eduhub.shared.exception.ErrorCode;
import java.util.*;
import org.junit.jupiter.api.Test;

class AdmissionNotificationQueryServiceTest {
    private final AdmissionPlanRepository plans = mock(AdmissionPlanRepository.class);
    private final StudentAdmissionRepository admissions = mock(StudentAdmissionRepository.class);
    private final NotificationFacade.AdmissionQueue notifications = mock(NotificationFacade.AdmissionQueue.class);
    private final AdmissionNotificationQueryService service =
            new AdmissionNotificationQueryService(plans, admissions, notifications);

    @Test
    void checksThePlanBeforeExposingProgressOrNotificationDetails() {
        assertThatThrownBy(() -> service.getProgress(7L))
                .isInstanceOfSatisfying(AdmissionPlanException.class, exception -> assertThat(exception.getErrorCode())
                        .isEqualTo(ErrorCode.ADMISSION_PLAN_NOT_FOUND));
        verifyNoInteractions(admissions, notifications);
    }

    @Test
    void passesOnlyTheSavedAdmissionIdsAndCurrentConfirmationState() {
        when(plans.findByIdAndDeletedFalse(7L))
                .thenReturn(Optional.of(AdmissionPlan.builder()
                        .state(AdmissionPlanStatus.CONFIRMING)
                        .build()));
        when(admissions.findIdsByPlanId(7L)).thenReturn(List.of(11L, 12L));
        service.getProgress(7L);
        verify(notifications).getNotificationProgress(7L, List.of(11L, 12L), true, false);
    }

    @Test
    void passesCompletionWhenConfirmationHasFinishedEvenWithNoSavedNotifications() {
        when(plans.findByIdAndDeletedFalse(7L))
                .thenReturn(Optional.of(AdmissionPlan.builder()
                        .state(AdmissionPlanStatus.PARTIALLY_CONFIRMED)
                        .build()));
        service.getProgress(7L);
        verify(notifications).getNotificationProgress(7L, List.of(), false, true);
    }

    @Test
    void searchesOnlyAdmissionIdsOfTheRequestedPlan() {
        when(plans.findByIdAndDeletedFalse(7L))
                .thenReturn(Optional.of(AdmissionPlan.builder().build()));
        when(admissions.findIdsByPlanId(7L)).thenReturn(List.of(11L, 12L));
        var request = new SearchAdmissionNotificationsRequest();
        request.setSize(100);
        service.searchNotifications(7L, request);
        verify(notifications).searchNotifications(List.of(11L, 12L), request);
    }
}
