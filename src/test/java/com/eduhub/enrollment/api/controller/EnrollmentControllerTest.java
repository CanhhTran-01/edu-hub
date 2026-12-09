package com.eduhub.enrollment.api.controller;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.eduhub.curriculum.domain.enums.SubjectType;
import com.eduhub.enrollment.api.dto.response.EnrollmentScopeResponse;
import com.eduhub.enrollment.api.dto.response.StudentRegistrationPageResponse;
import com.eduhub.enrollment.api.dto.response.StudentRegistrationPageResponse.RegisteredClassResponse;
import com.eduhub.enrollment.api.dto.response.StudentRegistrationPageResponse.RegistrationClassResponse;
import com.eduhub.enrollment.api.dto.response.StudentRegistrationPageResponse.RegistrationSemesterResponse;
import com.eduhub.enrollment.api.dto.response.StudentRegistrationPageResponse.RegistrationSubjectResponse;
import com.eduhub.enrollment.api.dto.response.StudentRegistrationScheduleOptionsResponse;
import com.eduhub.enrollment.api.dto.response.StudentRegistrationScheduleOptionsResponse.ScheduleOptionClassResponse;
import com.eduhub.enrollment.api.dto.response.StudentRegistrationScheduleOptionsResponse.ScheduleOptionSubjectResponse;
import com.eduhub.enrollment.api.exception.EnrollmentExceptionHandler;
import com.eduhub.enrollment.application.exception.EnrollmentException;
import com.eduhub.enrollment.application.service.EnrollmentApplicationService;
import com.eduhub.enrollment.domain.enums.RegistrationPeriodStatus;
import com.eduhub.scheduling.api.dto.response.ClassScheduleResponse;
import com.eduhub.shared.common.ApiResponseFactory;
import com.eduhub.shared.common.FieldErrorDetail;
import com.eduhub.shared.config.TimeConfig;
import com.eduhub.shared.exception.*;
import com.eduhub.shared.exception.ErrorCode;
import com.eduhub.shared.exception.GlobalExceptionHandler;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.*;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class EnrollmentControllerTest {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-11-18T17:30:00Z"),
            new TimeConfig().applicationClock().getZone());
    private final ApiResponseFactory apiResponseFactory = new ApiResponseFactory(CLOCK);
    private final EnrollmentApplicationService service = mock(EnrollmentApplicationService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new EnrollmentController(apiResponseFactory, service))
                .setControllerAdvice(
                        new EnrollmentExceptionHandler(apiResponseFactory),
                        new GlobalExceptionHandler(apiResponseFactory))
                .setCustomArgumentResolvers(new org.springframework.web.method.support.HandlerMethodArgumentResolver() {
                    @Override
                    public boolean supportsParameter(org.springframework.core.MethodParameter parameter) {
                        return parameter.getParameterType() == org.springframework.security.oauth2.jwt.Jwt.class;
                    }

                    @Override
                    public Object resolveArgument(
                            org.springframework.core.MethodParameter parameter,
                            org.springframework.web.method.support.ModelAndViewContainer container,
                            org.springframework.web.context.request.NativeWebRequest request,
                            org.springframework.web.bind.support.WebDataBinderFactory binderFactory) {
                        return org.springframework.security.oauth2.jwt.Jwt.withTokenValue("token")
                                .header("alg", "HS256")
                                .subject("student")
                                .build();
                    }
                })
                .build();
    }

    @Test
    void exposesRegistrationPageWithoutSemesterIdAndDisablesCaching() throws Exception {
        when(service.findRegistrationPage(any()))
                .thenReturn(new StudentRegistrationPageResponse(
                        RegistrationPeriodStatus.NO_PERIOD,
                        null,
                        null,
                        null,
                        null,
                        List.of(),
                        new EnrollmentScopeResponse(2026, "Phạm vi thử nghiệm"),
                        List.of(),
                        List.of(),
                        List.of()));

        mvc.perform(get("/api/v1/students/me/registration"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.data.status").value("NO_PERIOD"))
                .andExpect(jsonPath("$.data.enrollments").isEmpty());
    }

    @Test
    void serializesClassesWithoutSchedulesAndIncludesRegisteredLecturerNames() throws Exception {
        var neededClass = new RegistrationClassResponse(100L, "LHP100", "Nguyễn Văn An", 12, 90L);
        var advanceClass = new RegistrationClassResponse(101L, "LHP101", "Trần Thị Bình", 20, null);
        var neededSubject = new RegistrationSubjectResponse(
                5L, "HP000005", "Cơ sở dữ liệu", 3, SubjectType.REQUIRED, true, List.of(), List.of(neededClass));
        var advanceSubject = new RegistrationSubjectResponse(
                6L, "HP000006", "Khai phá dữ liệu", 3, SubjectType.ELECTIVE, true, List.of(), List.of(advanceClass));
        var registeredClass =
                new RegisteredClassResponse(90L, 5L, "HP000005", "Cơ sở dữ liệu", 100L, "LHP100", 3, "Nguyễn Văn An");
        when(service.findRegistrationPage(any()))
                .thenReturn(new StudentRegistrationPageResponse(
                        RegistrationPeriodStatus.OPEN,
                        new RegistrationSemesterResponse(
                                7L, "Học kỳ 1", LocalDate.of(2026, 9, 1), LocalDate.of(2026, 9, 3)),
                        3,
                        12,
                        25,
                        List.of(),
                        new EnrollmentScopeResponse(2026, "Phạm vi thử nghiệm"),
                        List.of(neededSubject),
                        List.of(advanceSubject),
                        List.of(registeredClass)));

        mvc.perform(get("/api/v1/students/me/registration"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.neededSubjects[0].classes[0].moduleClassId")
                        .value(100))
                .andExpect(jsonPath("$.data.neededSubjects[0].classes[0].schedules")
                        .doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.advanceSubjects[0].classes[0].moduleClassId")
                        .value(101))
                .andExpect(jsonPath("$.data.advanceSubjects[0].classes[0].schedules")
                        .doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.enrollments[0].lecturerName").value("Nguyễn Văn An"))
                .andExpect(jsonPath("$.data.enrollments[0].schedules").doesNotHaveJsonPath());
    }

    @Test
    void exposesCompleteClassSchedulesOnlyThroughScheduleOptions() throws Exception {
        var firstSession = ClassScheduleResponse.builder()
                .dayOfWeek(2)
                .lessonOrderStart(1)
                .lessonOrderEnd(3)
                .build();
        var secondSession = ClassScheduleResponse.builder()
                .dayOfWeek(4)
                .lessonOrderStart(7)
                .lessonOrderEnd(9)
                .build();
        var moduleClass = new ScheduleOptionClassResponse(100L, "LHP100", 0, List.of(firstSession, secondSession));
        var neededSubject = new ScheduleOptionSubjectResponse(5L, "HP000005", "Cơ sở dữ liệu", 3, List.of(moduleClass));
        when(service.findRegistrationScheduleOptions(any()))
                .thenReturn(
                        new StudentRegistrationScheduleOptionsResponse(7L, 12, 25, List.of(neededSubject), List.of()));

        mvc.perform(get("/api/v1/students/me/registration/schedule-options"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.data.semesterId").value(7))
                .andExpect(jsonPath("$.data.minimumCredits").value(12))
                .andExpect(jsonPath("$.data.maximumCredits").value(25))
                .andExpect(jsonPath("$.data.neededSubjects[0].classes[0].remainingSeats")
                        .value(0))
                .andExpect(jsonPath("$.data.neededSubjects[0].classes[0].schedules[0].dayOfWeek")
                        .value(2))
                .andExpect(jsonPath("$.data.neededSubjects[0].classes[0].schedules[1].lessonOrderEnd")
                        .value(9))
                .andExpect(jsonPath("$.data.advanceSubjects").isEmpty());
    }

    @Test
    void validatesTargetClassIdBeforeCallingService() throws Exception {
        mvc.perform(post("/api/v1/students/me/enrollments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"moduleClassId\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001));
        verifyNoInteractions(service);
    }

    @Test
    void keepsBusinessDetailsForMissingPrerequisites() throws Exception {
        when(service.registerModuleClass(any(), any()))
                .thenThrow(new EnrollmentException(
                        ErrorCode.PREREQUISITE_NOT_MET,
                        List.of(new FieldErrorDetail("prerequisites[4]", "Chưa đạt CS4"))));
        mvc.perform(post("/api/v1/students/me/enrollments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"moduleClassId\":100}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(4403))
                .andExpect(jsonPath("$.errors[0].field").value("prerequisites[4]"));
    }
}
