package com.eduhub.admission.api.controller;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.eduhub.admission.api.dto.request.CreateAdmissionPlanFromFileRequest;
import com.eduhub.admission.api.dto.request.DeleteAdmissionApplicantRequest;
import com.eduhub.admission.api.dto.request.ImportAdmissionApplicantsRequest;
import com.eduhub.admission.api.dto.response.AdmissionApplicantResponse;
import com.eduhub.admission.api.dto.response.AdmissionCapacityResponse;
import com.eduhub.admission.api.dto.response.AdmissionPlanLookupResponse;
import com.eduhub.admission.api.dto.response.AdmissionPlanResponse;
import com.eduhub.admission.api.exception.AdmissionExceptionHandler;
import com.eduhub.admission.application.exception.AdmissionImportScopeException;
import com.eduhub.admission.application.exception.AdmissionPlanException;
import com.eduhub.admission.application.service.*;
import com.eduhub.notification.api.dto.response.AdmissionNotificationProgressResponse;
import com.eduhub.shared.common.ApiResponseFactory;
import com.eduhub.shared.common.FieldErrorDetail;
import com.eduhub.shared.config.TimeConfig;
import com.eduhub.shared.exception.ErrorCode;
import com.eduhub.shared.exception.GlobalExceptionHandler;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class AdmissionControllerTest {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-11-18T17:30:00Z"),
            new TimeConfig().applicationClock().getZone());
    private final ApiResponseFactory apiResponseFactory = new ApiResponseFactory(CLOCK);
    private final AdmissionPlanningService planning = mock(AdmissionPlanningService.class);
    private final AdmissionImportService admissionImportService = mock(AdmissionImportService.class);
    private final AdmissionAllocationService allocationService = mock(AdmissionAllocationService.class);
    private final AdmissionApplicantCorrectionService correctionService =
            mock(AdmissionApplicantCorrectionService.class);
    private final AdmissionNotificationQueryService notificationQueryService =
            mock(AdmissionNotificationQueryService.class);
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        when(planning.getDefaultCapacityConfiguration()).thenReturn(new AdmissionCapacityResponse(40, 50, 15));
        mvc = MockMvcBuilders.standaloneSetup(
                        new AdmissionController(
                                apiResponseFactory,
                                planning,
                                allocationService,
                                mock(AdmissionConfirmationService.class)),
                        new AdmissionPlanAdjustmentController(
                                apiResponseFactory, admissionImportService, correctionService, allocationService),
                        new AdmissionNotificationController(apiResponseFactory, notificationQueryService))
                .setControllerAdvice(
                        new AdmissionExceptionHandler(apiResponseFactory),
                        new GlobalExceptionHandler(apiResponseFactory))
                .build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Bearer ignored", "Basic ignored"})
    void configurationDoesNotInspectAuthorization(String authorization) throws Exception {
        var request = get("/api/v1/student-admissions/configuration");
        if (!authorization.isEmpty()) request.header("Authorization", authorization);
        mvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reserve").value(15));
    }

    @ParameterizedTest
    @ValueSource(ints = {120, -1})
    void noLongerExposesPlanCreationFromAnEstimatedPopulation(int totalStudents) throws Exception {
        mvc.perform(post("/api/v1/student-admissions/plans")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"majorId\":1,\"cohortId\":8,\"totalStudents\":" + totalStudents + "}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCode.ENDPOINT_NOT_FOUND.getCode()));
        verifyNoInteractions(planning);
    }

    @Test
    void noLongerExposesManualNotificationRetry() throws Exception {
        mvc.perform(post("/api/v1/student-admissions/notifications/1/retry")).andExpect(status().isNotFound());
    }

    @Test
    void rejectsMissingUploadFileAsBadRequest() throws Exception {
        mvc.perform(multipart("/api/v1/student-admissions/plans/import")
                        .param("majorId", "1")
                        .param("cohortId", "1"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(planning);
    }

    @Test
    void requiresBothMajorAndCohortBeforeDownloadingTemplate() throws Exception {
        mvc.perform(get("/api/v1/student-admissions/template")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/student-admissions/template").param("majorId", "1"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/student-admissions/template").param("cohortId", "8"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(planning);
    }

    @Test
    void downloadsTemplateForTheSelectedMajorAndCohort() throws Exception {
        byte[] template = {1, 2, 3};
        when(planning.generateImportTemplate(1L, 8L)).thenReturn(template);
        mvc.perform(get("/api/v1/student-admissions/template")
                        .param("majorId", "1")
                        .param("cohortId", "8"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andExpect(header().string("Content-Disposition", "attachment; filename=admission-template.xlsx"))
                .andExpect(content().bytes(template));
        verify(planning).generateImportTemplate(1L, 8L);
    }

    @Test
    void requiresBothMajorAndCohortWhenCreatingAPlanFromFile() throws Exception {
        var file = new MockMultipartFile("file", "students.xlsx", "application/octet-stream", new byte[] {1});
        mvc.perform(multipart("/api/v1/student-admissions/plans/import")
                        .file(file)
                        .param("majorId", "1"))
                .andExpect(status().isBadRequest());
        mvc.perform(multipart("/api/v1/student-admissions/plans/import")
                        .file(file)
                        .param("cohortId", "8"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(planning);
    }

    @Test
    void returnsTheMismatchedFileAndSelectedCodesInTheImportError() throws Exception {
        when(planning.createPlanFromFile(any()))
                .thenThrow(new AdmissionImportScopeException(List.of(
                        new FieldErrorDetail("majorCode", "Ngành trong file: ATTT; ngành đã chọn: CNTT"),
                        new FieldErrorDetail("cohortCode", "Khóa trong file: CT9; khóa đã chọn: CT8"))));
        mvc.perform(multipart("/api/v1/student-admissions/plans/import")
                        .file(new MockMultipartFile(
                                "file", "students.xlsx", "application/octet-stream", new byte[] {1}))
                        .param("majorId", "1")
                        .param("cohortId", "8"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.ADMISSION_IMPORT_SCOPE_MISMATCH.getCode()))
                .andExpect(jsonPath("$.errors[0].field").value("majorCode"))
                .andExpect(jsonPath("$.errors[0].message").value("Ngành trong file: ATTT; ngành đã chọn: CNTT"))
                .andExpect(jsonPath("$.errors[1].field").value("cohortCode"))
                .andExpect(jsonPath("$.errors[1].message").value("Khóa trong file: CT9; khóa đã chọn: CT8"))
                .andExpect(jsonPath("$.path").value("/api/v1/student-admissions/plans/import"));
    }

    @Test
    void acceptsOnlyScopeAndFileWhenCreatingAPlan() throws Exception {
        var file = new MockMultipartFile("file", "students.xlsx", "application/octet-stream", new byte[] {1});
        mvc.perform(multipart("/api/v1/student-admissions/plans/import")
                        .file(file)
                        .param("majorId", "1")
                        .param("cohortId", "8"))
                .andExpect(status().isOk());
        verify(planning).createPlanFromFile(new CreateAdmissionPlanFromFileRequest(1L, 8L, file));
    }

    @Test
    void rejectsCapacityOverridesInsteadOfTrustingTheReadOnlyForm() throws Exception {
        mvc.perform(multipart("/api/v1/student-admissions/plans/import")
                        .file(new MockMultipartFile(
                                "file", "students.xlsx", "application/octet-stream", new byte[] {1}))
                        .param("majorId", "1")
                        .param("cohortId", "8")
                        .param("minCapacity", "30"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("minCapacity"));
        verifyNoInteractions(planning);
    }

    @Test
    void appliesTheSelectedScenarioAndReturnsTheNewPreviewRevision() throws Exception {
        when(allocationService.applyScenario(eq(7L), any()))
                .thenReturn(AdmissionPlanResponse.builder()
                        .id(7L)
                        .revision(4)
                        .state("PREVIEWED")
                        .selectedClassCount(2)
                        .canSelectScenario(true)
                        .canConfirm(true)
                        .build());
        mvc.perform(post("/api/v1/student-admissions/plans/7/scenario")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedRevision\":3,\"classCount\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.state").value("PREVIEWED"))
                .andExpect(jsonPath("$.data.revision").value(4))
                .andExpect(jsonPath("$.data.selectedClassCount").value(2))
                .andExpect(jsonPath("$.data.canSelectScenario").value(true));
        verify(allocationService)
                .applyScenario(
                        eq(7L),
                        argThat(request -> request.getExpectedRevision() == 3L && request.getClassCount() == 2));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{}",
                "{\"classCount\":2}",
                "{\"expectedRevision\":3}",
                "{\"expectedRevision\":null,\"classCount\":2}",
                "{\"expectedRevision\":3,\"classCount\":null}",
                "{\"expectedRevision\":-1,\"classCount\":2}",
                "{\"expectedRevision\":3,\"classCount\":0}",
                "{\"expectedRevision\":3,\"classCount\":100}",
                "{\"expectedRevision\":3,\"classCount\":2.5}",
                "{\"expectedRevision\":3,\"classCount\":\"2\"}",
                "{\"expectedRevision\":3,\"classCount\":true}",
                "{\"expectedRevision\":3.0,\"classCount\":2}",
                "{\"expectedRevision\":\"3\",\"classCount\":2}",
                "{\"expectedRevision\":true,\"classCount\":2}",
                "{\"expectedRevision\":3,\"classCount\":2147483648}",
                "{\"expectedRevision\":3,\"classCount\":2,\"targetSizes\":null}",
                "{\"expectedRevision\":9223372036854775808,\"classCount\":2}",
                "{\"expectedRevision\":3,\"classCount\":2,\"minCapacity\":40}"
            })
    void rejectsMissingInvalidOrUnsupportedScenarioSelectionFields(String body) throws Exception {
        mvc.perform(post("/api/v1/student-admissions/plans/7/scenario")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001))
                .andExpect(jsonPath("$.errors[0].field").exists());
        verifyNoInteractions(allocationService);
    }

    @Test
    void rejectsNonPositiveScenarioPlanIdBeforeCallingAllocationService() throws Exception {
        mvc.perform(post("/api/v1/student-admissions/plans/0/scenario")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedRevision\":3,\"classCount\":2}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.VALIDATION_ERROR.getCode()));
        verifyNoInteractions(allocationService);
    }

    @Test
    void acceptsARevisionBeyondTheIntegerRangeWithoutLosingPrecision() throws Exception {
        mvc.perform(post("/api/v1/student-admissions/plans/7/scenario")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedRevision\":2147483648,\"classCount\":2}"))
                .andExpect(status().isOk());
        verify(allocationService)
                .applyScenario(eq(7L), argThat(request -> request.getExpectedRevision() == 2147483648L));
    }

    @Test
    void returnsTheStaleRevisionErrorForScenarioSelection() throws Exception {
        when(allocationService.applyScenario(eq(7L), any()))
                .thenThrow(new AdmissionPlanException(ErrorCode.ADMISSION_STALE_PLAN));
        mvc.perform(post("/api/v1/student-admissions/plans/7/scenario")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedRevision\":3,\"classCount\":2}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(4132));
    }

    @Test
    void noLongerExposesPlanLookupById() throws Exception {
        mvc.perform(get("/api/v1/student-admissions/plans/7"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCode.ENDPOINT_NOT_FOUND.getCode()));
        verifyNoInteractions(planning);
    }

    @Test
    void returnsAnExplicitNullWhenTheSelectedScopeHasNoPlan() throws Exception {
        when(planning.findPlanByScope(1L, 8L)).thenReturn(new AdmissionPlanLookupResponse(1L, 8L, null));
        mvc.perform(get("/api/v1/student-admissions/plans/by-scope")
                        .param("majorId", "1")
                        .param("cohortId", "8"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.plan").value(org.hamcrest.Matchers.nullValue()));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "/api/v1/administrative-classes",
                "/api/v1/administrative-classes/from-admission-plan",
                "/api/v1/student-admissions/plans/7/allocation/preview"
            })
    void removesTheManualClassPreparationAndPreviewEndpoints(String endpoint) throws Exception {
        mvc.perform(post(endpoint)).andExpect(status().isNotFound());
    }

    @Test
    void updatesAnInvalidApplicantThroughTheAdjustmentController() throws Exception {
        mvc.perform(patch("/api/v1/student-admissions/plans/7/applicants/11")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedRevision\":3,\"email\":null}"))
                .andExpect(status().isOk());
        verify(correctionService)
                .updateApplicant(
                        eq(7L),
                        eq(11L),
                        argThat(request -> request.getExpectedRevision() == 3L
                                && request.hasField("email")
                                && request.getEmail() == null
                                && !request.hasField("fullName")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"expectedRevision\":null}", "{\"expectedRevision\":-1}"})
    void rejectsInvalidCorrectionRevisionBeforeCallingCorrectionService(String body) throws Exception {
        mvc.perform(patch("/api/v1/student-admissions/plans/7/applicants/11")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.VALIDATION_ERROR.getCode()))
                .andExpect(jsonPath("$.errors[0].field").value("expectedRevision"));
        verifyNoInteractions(correctionService);
    }

    @Test
    void removesAnApplicantThroughTheAdjustmentControllerAndReturnsTheUpdatedPlan() throws Exception {
        when(correctionService.deleteApplicant(7L, 11L, new DeleteAdmissionApplicantRequest(3L)))
                .thenReturn(AdmissionPlanResponse.builder()
                        .id(7L)
                        .revision(4)
                        .applicants(List.of())
                        .build());

        mvc.perform(delete("/api/v1/student-admissions/plans/7/applicants/11").param("expectedRevision", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(7))
                .andExpect(jsonPath("$.data.revision").value(4))
                .andExpect(jsonPath("$.data.applicants").isEmpty());

        verify(correctionService).deleteApplicant(7L, 11L, new DeleteAdmissionApplicantRequest(3L));
    }

    @Test
    void requiresTheRevisionQueryParameterForRemoval() throws Exception {
        mvc.perform(delete("/api/v1/student-admissions/plans/7/applicants/11"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.VALIDATION_ERROR.getCode()))
                .andExpect(jsonPath("$.errors[0].field").value("expectedRevision"));
        verifyNoInteractions(correctionService);
    }

    @Test
    void doesNotReadTheRemovalRevisionFromAJsonBody() throws Exception {
        mvc.perform(delete("/api/v1/student-admissions/plans/7/applicants/11")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedRevision\":3}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("expectedRevision"));
        verifyNoInteractions(correctionService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "1.5", "invalid"})
    void rejectsInvalidRemovalRevisions(String revision) throws Exception {
        mvc.perform(delete("/api/v1/student-admissions/plans/7/applicants/11").param("expectedRevision", revision))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.VALIDATION_ERROR.getCode()))
                .andExpect(jsonPath("$.errors[0].field").value("expectedRevision"));
        verifyNoInteractions(correctionService);
    }

    @Test
    void returnsTheStaleRevisionErrorForRemoval() throws Exception {
        when(correctionService.deleteApplicant(7L, 11L, new DeleteAdmissionApplicantRequest(3L)))
                .thenThrow(new AdmissionPlanException(ErrorCode.ADMISSION_STALE_PLAN));
        mvc.perform(delete("/api/v1/student-admissions/plans/7/applicants/11").param("expectedRevision", "3"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(4132));
    }

    @ParameterizedTest
    @ValueSource(strings = {"state", "studentId", "reuseAccount", "providedFields"})
    void rejectsSystemFieldsEvenWhenTheyAreNull(String fieldName) throws Exception {
        mvc.perform(patch("/api/v1/student-admissions/plans/7/applicants/11")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedRevision\":3,\"" + fieldName + "\":null}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value(fieldName));
        verifyNoInteractions(correctionService);
    }

    @Test
    void appliesTheAdmissionExceptionHandlerToTheAdjustmentController() throws Exception {
        when(admissionImportService.importApplicants(anyLong(), any()))
                .thenThrow(new AdmissionPlanException(ErrorCode.ADMISSION_STALE_PLAN));
        mvc.perform(multipart("/api/v1/student-admissions/plans/7/applicants")
                        .file(new MockMultipartFile(
                                "file", "students.xlsx", "application/octet-stream", new byte[] {1}))
                        .param("expectedRevision", "3"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(4132));
    }

    @Test
    void readsEmailProgressWithoutCachingOrStartingAnotherSend() throws Exception {
        when(notificationQueryService.getProgress(7L))
                .thenReturn(new AdmissionNotificationProgressResponse(
                        7L, 2, 1, 0, 0, 1, 0, 2, new java.math.BigDecimal("100.00"), true, true));
        mvc.perform(get("/api/v1/student-admissions/plans/7/notifications/progress"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.isComplete").value(true))
                .andExpect(jsonPath("$.data.completionPercentage").value(100))
                .andExpect(jsonPath("$.data.complete").doesNotExist());
        verify(notificationQueryService).getProgress(7L);
        verifyNoInteractions(planning, admissionImportService);
    }

    @Test
    void validatesNotificationPaginationAndDeliveryState() throws Exception {
        mvc.perform(get("/api/v1/student-admissions/plans/7/notifications/details")
                        .param("size", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.VALIDATION_ERROR.getCode()))
                .andExpect(jsonPath("$.errors[0].field").value("size"));
        mvc.perform(get("/api/v1/student-admissions/plans/7/notifications/details")
                        .param("page", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("page"));
        mvc.perform(get("/api/v1/student-admissions/plans/7/notifications/details")
                        .param("deliveryState", "UNKNOWN"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(notificationQueryService);
    }

    @Test
    void passesTheExistingPlanRevisionAndFileTogetherToTheImportService() throws Exception {
        var file = new MockMultipartFile("file", "students.xlsx", "application/octet-stream", new byte[] {1});

        mvc.perform(multipart("/api/v1/student-admissions/plans/7/applicants")
                        .file(file)
                        .param("expectedRevision", "3"))
                .andExpect(status().isOk());

        verify(admissionImportService).importApplicants(7L, new ImportAdmissionApplicantsRequest(3, file));
    }

    @Test
    void returnsPlanAndApplicantDetailsForTheSelectedScope() throws Exception {
        var planResponse = AdmissionPlanResponse.builder()
                .id(7L)
                .revision(3)
                .majorId(1L)
                .cohortId(8L)
                .totalStudents(1)
                .capacity(new AdmissionCapacityResponse(40, 50, 15))
                .state("DRAFT")
                .classes(List.of())
                .scenarios(List.of())
                .applicants(List.of(AdmissionApplicantResponse.builder()
                        .id(11L)
                        .rowNumber(6)
                        .citizenId("012345678901")
                        .state("VALID")
                        .reusingAccount(true)
                        .warnings(List.of())
                        .build()))
                .warnings(List.of())
                .build();
        when(planning.findPlanByScope(1L, 8L)).thenReturn(new AdmissionPlanLookupResponse(1L, 8L, planResponse));

        mvc.perform(get("/api/v1/student-admissions/plans/by-scope")
                        .param("majorId", "1")
                        .param("cohortId", "8"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.majorId").value(1))
                .andExpect(jsonPath("$.data.cohortId").value(8))
                .andExpect(jsonPath("$.data.plan.id").value(7))
                .andExpect(jsonPath("$.data.plan.revision").value(3))
                .andExpect(jsonPath("$.data.plan.capacity.minimum").value(40))
                .andExpect(jsonPath("$.data.plan.capacity.maximum").value(50))
                .andExpect(jsonPath("$.data.plan.capacity.reserve").value(15))
                .andExpect(jsonPath("$.data.plan.state").value("DRAFT"))
                .andExpect(jsonPath("$.data.plan.applicants[0].rowNumber").value(6))
                .andExpect(jsonPath("$.data.plan.applicants[0].citizenId").value("012345678901"))
                .andExpect(jsonPath("$.data.plan.applicants[0].reusingAccount").value(true))
                .andExpect(jsonPath("$.data.plan.applicants[0].reuseAccount").doesNotExist())
                .andExpect(jsonPath("$.data.plan.applicants[0].warnings").isEmpty());
        verify(planning).findPlanByScope(1L, 8L);
    }

    @ParameterizedTest
    @CsvSource({"0, 8", "1, -1"})
    void rejectsNonPositiveScopeIdWithTheExistingErrorEnvelope(String majorId, String cohortId) throws Exception {
        mvc.perform(get("/api/v1/student-admissions/plans/by-scope")
                        .param("majorId", majorId)
                        .param("cohortId", cohortId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value(ErrorCode.VALIDATION_ERROR.getCode()))
                .andExpect(jsonPath("$.message").value(ErrorCode.VALIDATION_ERROR.getMessage()))
                .andExpect(jsonPath("$.path").value("/api/v1/student-admissions/plans/by-scope"))
                .andExpect(jsonPath("$.stackTrace").doesNotExist());
        verifyNoInteractions(planning);
    }
}
