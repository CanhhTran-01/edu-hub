package com.eduhub.aiassistant.api.controller;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.eduhub.academic.api.dto.request.GpaSimulationRequest;
import com.eduhub.academic.api.dto.response.GpaSimulationPreviewResponse;
import com.eduhub.academic.api.dto.response.GpaSimulationSnapshotResponse;
import com.eduhub.academic.application.exception.GpaSimulationException;
import com.eduhub.aiassistant.api.dto.response.GpaSimulationCommentResponse;
import com.eduhub.aiassistant.api.exception.AiAssistantExceptionHandler;
import com.eduhub.aiassistant.application.exception.AiAssistantException;
import com.eduhub.aiassistant.application.service.AiGpaSimulationService;
import com.eduhub.aiassistant.application.service.AiGpaSimulationService.SimulationCommentListener;
import com.eduhub.aiassistant.infrastructure.config.AiAdvisorProperties;
import com.eduhub.identity.application.exception.IdentityAuthenticationException;
import com.eduhub.shared.common.ApiResponseFactory;
import com.eduhub.shared.exception.*;
import com.eduhub.shared.exception.ErrorCode;
import com.eduhub.shared.exception.GlobalExceptionHandler;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledFuture;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class AiGpaSimulationControllerTest {
    AiGpaSimulationService service = mock(AiGpaSimulationService.class);
    Jwt principal = Jwt.withTokenValue("token")
            .header("alg", "HS256")
            .subject("student")
            .build();
    TaskScheduler scheduler = mock(TaskScheduler.class);
    MockMvc mvc;

    @BeforeEach
    void setup() {
        var responses = new ApiResponseFactory(
                Clock.fixed(Instant.parse("2026-11-27T00:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh")));
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(principal));
        mvc = MockMvcBuilders.standaloneSetup(
                        new AiGpaSimulationController(service, responses, new AiAdvisorProperties(), scheduler))
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .setControllerAdvice(new AiAssistantExceptionHandler(responses), new GlobalExceptionHandler(responses))
                .build();
    }

    @AfterEach
    void clearPrincipal() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void snapshotReturnsJsonWithoutBrowserCaching() throws Exception {
        when(service.findMySnapshot(principal))
                .thenReturn(GpaSimulationSnapshotResponse.builder()
                        .snapshotRef("a".repeat(64))
                        .semesterTargetGpa(new BigDecimal("3.5"))
                        .graduationTargetGpa(new BigDecimal("3.2"))
                        .courses(List.of())
                        .gradeOptions(List.of())
                        .build());
        mvc.perform(get("/api/v1/ai/what-if/snapshot"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.snapshotRef").value("a".repeat(64)))
                .andExpect(jsonPath("$.data.semesterTargetGpa").value(3.5))
                .andExpect(jsonPath("$.data.graduationTargetGpa").value(3.2));
        verify(service).findMySnapshot(principal);
    }

    @Test
    void numericAssumptionsBindWithoutASessionOrChatMessage() throws Exception {
        when(service.analyzeMySimulation(eq(principal), any()))
                .thenReturn(new GpaSimulationCommentResponse(
                        GpaSimulationPreviewResponse.builder()
                                .semesterGpa(new BigDecimal("3.25"))
                                .build(),
                        "Nhận xét tạm thời."));
        mvc.perform(post("/api/v1/ai/what-if/analyze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("{\"enrollmentId\":11,\"grade4\":2.500}")))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data.comment").value("Nhận xét tạm thời."))
                .andExpect(jsonPath("$.data.sessionId").doesNotExist())
                .andExpect(jsonPath("$.data.messageId").doesNotExist());
        var request = ArgumentCaptor.forClass(GpaSimulationRequest.class);
        verify(service).analyzeMySimulation(eq(principal), request.capture());
        assertThat(request.getValue().assumptions().getFirst().grade4()).isEqualByComparingTo("2.5");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"enrollmentId\":\"11\",\"grade4\":2}",
                "{\"enrollmentId\":11.5,\"grade4\":2}",
                "{\"enrollmentId\":true,\"grade4\":2}",
                "{\"enrollmentId\":11,\"grade4\":\"2\"}",
                "{\"enrollmentId\":11,\"grade4\":null}",
                "{\"enrollmentId\":11,\"grade4\":true}",
                "{\"enrollmentId\":11,\"grade4\":2,\"locked\":true}",
                "{\"enrollmentId\":11,\"grade4\":4.1}",
                "{\"enrollmentId\":0,\"grade4\":2}",
                "{\"enrollmentId\":11,\"grade4\":2.501}"
            })
    void rejectsCoercibleOrUnknownAssumptionFields(String assumption) throws Exception {
        mvc.perform(post("/api/v1/ai/what-if/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(assumption)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001))
                .andExpect(jsonPath("$.errors[0].field").exists());
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"sessionId", "semesterId", "semesterTargetGpa", "graduationTargetGpa"})
    void rejectsClientIdentitySessionAndTargetFieldsEvenWhenNull(String field) throws Exception {
        String request = body("{\"enrollmentId\":11,\"grade4\":2}");
        request = request.substring(0, request.length() - 1) + ",\"" + field + "\":null}";
        mvc.perform(post("/api/v1/ai/what-if/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value(field));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"preview", "analyze", "analyze/stream"})
    void rejectsMalformedSnapshotReferenceAtEveryWhatIfEndpoint(String endpoint) throws Exception {
        mvc.perform(post("/api/v1/ai/what-if/" + endpoint)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"snapshotRef\":\"old\",\"assumptions\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(1001))
                .andExpect(jsonPath("$.errors[0].field").value("snapshotRef"));
        verifyNoInteractions(service);
    }

    @Test
    void staleSnapshotAndCapacityErrorsPreserveTheirHttpContract() throws Exception {
        when(service.previewMyGpa(eq(principal), any()))
                .thenThrow(new GpaSimulationException(ErrorCode.GPA_SIMULATION_SNAPSHOT_CHANGED));
        mvc.perform(post("/api/v1/ai/what-if/preview")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("{\"enrollmentId\":11,\"grade4\":2}")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(4801));
        when(service.analyzeMySimulation(eq(principal), any()))
                .thenThrow(new AiAssistantException(ErrorCode.AI_ADVISOR_CAPACITY_EXCEEDED));
        mvc.perform(post("/api/v1/ai/what-if/analyze")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("{\"enrollmentId\":11,\"grade4\":2}")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "10"));
    }

    @Test
    void commentStreamReturnsPreviewThenTheModelDeltasAsSeparateSseEvents() throws Exception {
        when(scheduler.getClock()).thenReturn(Clock.systemUTC());
        var heartbeat = mock(ScheduledFuture.class);
        doReturn(heartbeat)
                .when(scheduler)
                .scheduleWithFixedDelay(any(Runnable.class), any(Instant.class), any(Duration.class));
        when(service.streamMySimulation(eq(principal), any(), any())).thenAnswer(invocation -> {
            SimulationCommentListener listener = invocation.getArgument(2);
            listener.onPreview(
                    GpaSimulationPreviewResponse.builder()
                            .semesterGpa(new BigDecimal("3.25"))
                            .build(),
                    "GPA theo giả định là 3.25.");
            listener.onText("Đoạn đầu ");
            listener.onText("và phần cuối.");
            listener.onComplete();
            return CompletableFuture.completedFuture(null);
        });

        var stream = mvc.perform(post("/api/v1/ai/what-if/analyze/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .content(body("{\"enrollmentId\":11,\"grade4\":2}")))
                .andExpect(request().asyncStarted())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("X-Accel-Buffering", "no"))
                .andReturn();
        var frames = mvc.perform(asyncDispatch(stream))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(frames.lines().filter(line -> line.startsWith("event:")).toList())
                .containsExactly(
                        "event:simulation.preview",
                        "event:simulation.delta",
                        "event:simulation.delta",
                        "event:simulation.completed");
        assertThat(frames).contains("\"semesterGpa\":3.25", "GPA theo giả định là 3.25.", "Đoạn đầu ", "và phần cuối.");
        verify(heartbeat).cancel(false);
    }

    @Test
    void staleSnapshotStillReturnsJsonBeforeOpeningTheCommentStream() throws Exception {
        when(service.streamMySimulation(eq(principal), any(), any()))
                .thenThrow(new GpaSimulationException(ErrorCode.GPA_SIMULATION_SNAPSHOT_CHANGED));

        mvc.perform(post("/api/v1/ai/what-if/analyze/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .content(body("{\"enrollmentId\":11,\"grade4\":2}")))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(4801));
        verifyNoInteractions(scheduler);
    }

    @Test
    void unauthenticatedSessionReturnsJsonWithTheStreamAcceptHeader() throws Exception {
        when(service.streamMySimulation(eq(principal), any(), any()))
                .thenThrow(new IdentityAuthenticationException(ErrorCode.UNAUTHENTICATED));

        mvc.perform(post("/api/v1/ai/what-if/analyze/stream")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM, MediaType.APPLICATION_JSON)
                        .content(body("{\"enrollmentId\":11,\"grade4\":2}")))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(4000));
        verifyNoInteractions(scheduler);
    }

    private String body(String assumption) {
        return "{\"snapshotRef\":\"" + "a".repeat(64) + "\",\"assumptions\":[" + assumption + "]}";
    }
}
