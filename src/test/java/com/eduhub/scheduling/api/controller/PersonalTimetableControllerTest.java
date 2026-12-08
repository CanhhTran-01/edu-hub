package com.eduhub.scheduling.api.controller;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.eduhub.scheduling.api.dto.response.*;
import com.eduhub.scheduling.api.dto.response.SemesterResponse;
import com.eduhub.scheduling.api.dto.response.WeeklyTimetableResponse;
import com.eduhub.scheduling.api.dto.response.WeeklyTimetableResponse.WeeklySessionResponse;
import com.eduhub.scheduling.api.exception.TimetableExceptionHandler;
import com.eduhub.scheduling.application.exception.TimetableException;
import com.eduhub.scheduling.application.service.PersonalTimetableQueryService;
import com.eduhub.shared.common.ApiResponseFactory;
import com.eduhub.shared.common.FieldErrorDetail;
import com.eduhub.shared.config.TimeConfig;
import com.eduhub.shared.exception.ErrorCode;
import com.eduhub.shared.exception.GlobalExceptionHandler;
import java.time.*;
import java.util.List;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class PersonalTimetableControllerTest {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-11-18T17:30:00Z"),
            new TimeConfig().applicationClock().getZone());
    private final ApiResponseFactory apiResponseFactory = new ApiResponseFactory(CLOCK);
    PersonalTimetableQueryService service = mock(PersonalTimetableQueryService.class);
    Jwt principal = Jwt.withTokenValue("token")
            .header("alg", "HS256")
            .subject("student")
            .claim("token_use", "ACCESS")
            .build();
    MockMvc mvc;

    @BeforeEach
    void setup() {
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(principal));
        mvc = MockMvcBuilders.standaloneSetup(new PersonalTimetableController(apiResponseFactory, service))
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(
                        new TimetableExceptionHandler(apiResponseFactory),
                        new GlobalExceptionHandler(apiResponseFactory))
                .build();
    }

    @AfterEach
    void cleanup() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void bindsPersonalRoutesWithoutClassCodeAndSerializesLocalLessonTime() throws Exception {
        var monday = LocalDate.of(2026, 11, 16);
        var session = new WeeklySessionResponse(
                1L,
                2L,
                "MC2",
                3L,
                "CS3",
                "Học phần",
                4L,
                "Giảng viên",
                monday,
                2,
                1,
                3,
                1,
                LocalTime.of(7, 0),
                LocalTime.of(9, 25),
                5L,
                "101-TA1",
                "TA1",
                "101");
        when(service.findPersonalTimetableForStudent(eq(principal), eq(2L), any()))
                .thenReturn(new WeeklyTimetableResponse(
                        SemesterResponse.builder().id(2L).build(),
                        monday,
                        monday.plusDays(6),
                        List.of(session),
                        List.of()));
        mvc.perform(get("/api/v1/students/me/semesters/2/timetable").param("weekStartDate", "2026-11-16"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.sessions[0].startTime").value("07:00"))
                .andExpect(jsonPath("$.data.sessions[0].date").value("2026-11-16"));
        mvc.perform(get("/api/v1/lecturers/me/semesters/2/timetable").param("weekStartDate", "2026-11-16"))
                .andExpect(status().isOk());
        verify(service)
                .findPersonalTimetableForLecturer(
                        eq(principal), eq(2L), argThat(request -> monday.equals(request.getWeekStartDate())));
    }

    @Test
    void bindsModuleClassCodeAndWeekForSemesterRoute() throws Exception {
        var monday = LocalDate.of(2026, 11, 16);
        when(service.findModuleClassTimetable(eq(principal), eq(2L), any()))
                .thenReturn(new WeeklyTimetableResponse(
                        SemesterResponse.builder().id(2L).build(), monday, monday.plusDays(6), List.of(), List.of()));

        mvc.perform(get("/api/v1/semesters/2/weekly-timetable")
                        .param("moduleClassCode", "MC_2_CS3_001")
                        .param("weekStartDate", "2026-11-16"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.semester.id").value(2))
                .andExpect(jsonPath("$.data.sessions").isEmpty());
        verify(service)
                .findModuleClassTimetable(
                        eq(principal),
                        eq(2L),
                        argThat(request -> monday.equals(request.getWeekStartDate())
                                && "MC_2_CS3_001".equals(request.getModuleClassCode())));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t\n"})
    void rejectsMissingOrBlankModuleClassCodeBeforeQuerying(String moduleClassCode) throws Exception {
        var request = get("/api/v1/semesters/2/weekly-timetable")
                .param("weekStartDate", "2026-11-16")
                .param("moduleClassId", "100");
        if (moduleClassCode != null) request.param("moduleClassCode", moduleClassCode);

        mvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001))
                .andExpect(jsonPath("$.errors[0].field").value("moduleClassCode"));
        verifyNoInteractions(service);
    }

    @Test
    void returnsNotFoundWithClassCodeFieldWhenCodeDoesNotBelongToSemester() throws Exception {
        when(service.findModuleClassTimetable(eq(principal), eq(2L), any()))
                .thenThrow(new TimetableException(
                        ErrorCode.MODULE_CLASS_NOT_FOUND,
                        List.of(new FieldErrorDetail(
                                "moduleClassCode", "Không tìm thấy lớp học phần trong kỳ đã chọn"))));

        mvc.perform(get("/api/v1/semesters/2/weekly-timetable")
                        .param("moduleClassCode", "MC_3_CS3_001")
                        .param("weekStartDate", "2026-11-16"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(4301))
                .andExpect(jsonPath("$.errors[0].field").value("moduleClassCode"));
    }

    @Test
    void rejectsMissingOrMalformedWeekBeforeQuerying() throws Exception {
        mvc.perform(get("/api/v1/students/me/semesters/2/timetable")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/students/me/semesters/2/timetable").param("weekStartDate", "bad"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/semesters/2/weekly-timetable").param("moduleClassCode", "MC100"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("weekStartDate"));
        mvc.perform(get("/api/v1/semesters/2/weekly-timetable")
                        .param("moduleClassCode", "MC100")
                        .param("weekStartDate", "bad"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }
}
