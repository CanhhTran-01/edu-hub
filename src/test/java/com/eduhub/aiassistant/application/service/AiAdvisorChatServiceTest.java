package com.eduhub.aiassistant.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.eduhub.academic.api.dto.response.AcademicProgressResponse;
import com.eduhub.academic.api.dto.response.AdvisorAcademicProfileResponse;
import com.eduhub.academic.api.dto.response.GpaGoalResponse;
import com.eduhub.academic.api.dto.response.GpaSimulationSnapshotResponse;
import com.eduhub.academic.api.dto.response.GraduationGoalResponse;
import com.eduhub.academic.api.dto.response.PrerequisiteImpactResponse;
import com.eduhub.academic.api.dto.response.PrerequisiteImpactResponse.*;
import com.eduhub.academic.domain.enums.AcademicRequirementStatus;
import com.eduhub.academic.domain.enums.GpaGoalStatus;
import com.eduhub.academic.domain.enums.GraduationGoalStatus;
import com.eduhub.academic.domain.enums.PrerequisiteAnalysisScope;
import com.eduhub.academic.domain.enums.PrerequisiteAnalysisStatus;
import com.eduhub.aiassistant.api.dto.request.AdvisorChatRequest;
import com.eduhub.aiassistant.api.dto.response.AdvisorChatConfigResponse.ChatModelResponse;
import com.eduhub.aiassistant.api.dto.response.ChatResponse;
import com.eduhub.aiassistant.application.exception.AiAssistantException;
import com.eduhub.aiassistant.application.port.*;
import com.eduhub.aiassistant.application.port.AiAdvisorModelPort;
import com.eduhub.aiassistant.application.port.KnowledgeChunkPort;
import com.eduhub.aiassistant.application.service.AdvisorChatExecution.ModelUsage;
import com.eduhub.aiassistant.application.validation.AiAssistantRequestValidator;
import com.eduhub.aiassistant.domain.enums.AdvisorRequestState;
import com.eduhub.aiassistant.infrastructure.adapter.AiTokenCounter;
import com.eduhub.aiassistant.infrastructure.adapter.OllamaChatModelCatalog;
import com.eduhub.aiassistant.infrastructure.config.*;
import com.eduhub.aiassistant.infrastructure.config.AiAdvisorProperties;
import com.eduhub.aiassistant.infrastructure.config.AiRagProperties;
import com.eduhub.enrollment.api.dto.response.MinimumExamScoreResponse;
import com.eduhub.enrollment.api.dto.response.MinimumExamScoreResponse.GradeThresholdResponse;
import com.eduhub.enrollment.domain.enums.MinimumExamScoreStatus;
import com.eduhub.identity.api.dto.response.UserInfoResponse;
import com.eduhub.people.application.facade.PeopleFacade;
import com.eduhub.scheduling.api.dto.response.SemesterResponse;
import com.eduhub.shared.exception.ErrorCode;
import com.eduhub.shared.outbox.TelemetryEvent;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.Semaphore;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.security.oauth2.jwt.Jwt;

class AiAdvisorChatServiceTest {
    private static final ValidatorFactory VALIDATOR_FACTORY = Validation.buildDefaultValidatorFactory();

    AiAccessService access = mock(AiAccessService.class);
    ChatHistoryService history = mock(ChatHistoryService.class);
    AiAdvisorModelPort model = mock(AiAdvisorModelPort.class);
    ApplicationEventPublisher telemetryEvents = mock(ApplicationEventPublisher.class);
    PeopleFacade.Academic peopleAcademic = mock(PeopleFacade.Academic.class);
    OllamaChatModelCatalog modelCatalog = mock(OllamaChatModelCatalog.class);
    AiQuestionRateLimiter limiter = mock(AiQuestionRateLimiter.class);
    AiTokenCounter counter = mock(AiTokenCounter.class);
    AsyncTaskExecutor executor = mock(AsyncTaskExecutor.class);
    TaskScheduler scheduler = mock(TaskScheduler.class);
    AiAdvisorProperties settings = new AiAdvisorProperties();
    AiRagProperties ragSettings = new AiRagProperties();
    Clock clock = mock(Clock.class);
    Jwt principal =
            Jwt.withTokenValue("test").header("alg", "HS256").claim("uid", 7L).build();
    List<Runnable> workers = new ArrayList<>();
    List<String> events = new ArrayList<>();
    Semaphore capacity = new Semaphore(settings.getMaximumConcurrentRequests());
    AiAdvisorChatService service;

    @BeforeEach
    @SuppressWarnings({"unchecked", "rawtypes"})
    void prepare() {
        when(clock.instant()).thenReturn(Instant.parse("2026-11-25T17:00:00Z"));
        when(clock.getZone()).thenReturn(ZoneId.of("Asia/Ho_Chi_Minh"));
        when(peopleAcademic.findStudentCodeByUserId(7L)).thenReturn(Optional.of("CT070101"));
        ragSettings.setFallbackMessage("Chưa đủ căn cứ.");
        when(modelCatalog.findChatModel(settings.getDefaultChatModel()))
                .thenReturn(Optional.of(new ChatModelResponse(settings.getDefaultChatModel(), true)));
        when(access.requireStudent(any())).thenAnswer(invocation -> {
            Jwt jwt = invocation.getArgument(0);
            if (jwt == null) throw new AiAssistantException(ErrorCode.UNAUTHENTICATED);
            return UserInfoResponse.builder().id(jwt.getClaim("uid")).build();
        });
        when(history.loadConversation(anyLong(), any()))
                .thenReturn(new ChatHistoryService.ConversationContext(null, null, List.of()));
        when(history.recordExchange(any(), any(), anyString(), anyString(), anyList()))
                .thenAnswer(invocation -> ChatResponse.builder()
                        .sessionId("3")
                        .messageId("11")
                        .content(invocation.getArgument(3))
                        .citations(List.of())
                        .build());
        when(history.recordExchange(any(), any(), anyString(), anyString(), anyList(), any()))
                .thenAnswer(invocation -> ChatResponse.builder()
                        .sessionId("3")
                        .messageId("11")
                        .content(invocation.getArgument(3))
                        .payload(invocation.getArgument(5))
                        .citations(List.of())
                        .build());
        when(scheduler.schedule(any(Runnable.class), any(Instant.class))).thenReturn(mock(ScheduledFuture.class));
        when(scheduler.scheduleWithFixedDelay(any(Runnable.class), any(Duration.class)))
                .thenReturn(mock(ScheduledFuture.class));
        doAnswer(invocation -> {
                    workers.add(invocation.getArgument(0));
                    return null;
                })
                .when(executor)
                .execute(any(Runnable.class));
        service = new AiAdvisorChatService(
                access,
                new AiAssistantRequestValidator(VALIDATOR_FACTORY.getValidator()),
                history,
                model,
                new AiUsageTelemetryPublisher(telemetryEvents, peopleAcademic),
                modelCatalog,
                limiter,
                settings,
                ragSettings,
                counter,
                clock,
                executor,
                scheduler,
                capacity);
    }

    @AfterAll
    static void closeValidatorFactory() {
        VALIDATOR_FACTORY.close();
    }

    @Test
    void rejectsInvalidDirectChatRequestsBeforeLookingUpConversationOrModel() {
        var missingRequestId = request();
        missingRequestId.setClientRequestId(null);
        var blankMessage = request();
        blankMessage.setMessage("\u2003");
        var oversizedMessage = request();
        oversizedMessage.setMessage("a".repeat(2001));
        var oversizedSessionId = request();
        oversizedSessionId.setSessionId("1".repeat(21));

        for (var invalidRequest :
                Arrays.asList(null, missingRequestId, blankMessage, oversizedMessage, oversizedSessionId)) {
            assertThatThrownBy(() -> service.prepareChat(principal, invalidRequest))
                    .isInstanceOfSatisfying(AiAssistantException.class, exception -> {
                        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
                        assertThat(exception.getFieldErrors()).isEmpty();
                    });
        }
        verifyNoInteractions(history, modelCatalog, limiter);
    }

    @Test
    void publishesOneChatUsageEventWithStudentCodeAndTotalsAcrossModelCalls() {
        when(model.answer(any(), anyList())).thenAnswer(invocation -> {
            AdvisorChatExecution execution = invocation.getArgument(0);
            execution.beforeModelCall("context");
            execution.recordModelUsage(new ModelUsage(20, 12, Duration.ofMillis(1500), Duration.ofMillis(600)));
            execution.beforeModelCall("context");
            execution.recordModelUsage(new ModelUsage(45, 8, Duration.ofMillis(750), Duration.ofMillis(400)));
            return "Xin chào";
        });

        var execution = start(request());
        workers.removeFirst().run();

        var event = captureUsageEvent();
        assertThat(event.eventId()).isEqualTo(execution.getRequestId());
        assertThat(event.traceId()).isEqualTo(execution.getRequestId().toString());
        assertThat(event.eventType()).isEqualTo("ai.usage");
        assertThat(event.schemaVersion()).isEqualTo(1);
        assertThat(event.occurredAt()).isEqualTo(clock.instant());
        assertThat(event.payload().get("userId")).isEqualTo("CT070101");
        assertThat(event.payload().get("feature")).isEqualTo("chat");
        assertThat(event.payload().get("model")).isEqualTo(execution.getChatModel());
        assertThat(event.payload().get("status")).isEqualTo("SUCCESS");
        assertThat(event.payload().get("promptTokens")).isEqualTo(65L);
        assertThat(event.payload().get("completionTokens")).isEqualTo(20L);
        assertThat(event.payload().get("totalDurationMs")).isEqualTo(2250L);
        assertThat(event.payload().get("evalDurationMs")).isEqualTo(1000L);
        assertThat(event.payload().get("tokensPerSecond")).isEqualTo(20.0);
        assertThat(event.payload().get("extra"))
                .isEqualTo(Map.of(
                        "modelCalls",
                        2,
                        "toolCalls",
                        0,
                        "thinking",
                        execution.isThinkingEnabled(),
                        "stopReason",
                        "COMPLETED",
                        "usageIncomplete",
                        false));
        assertThat(event.payload()).doesNotContainKeys("question", "answer", "reservedTokens");
        verify(peopleAcademic).findStudentCodeByUserId(7L);
    }

    @Test
    void publishesEachStartedToolWithItsOwnIdAndTimestampWhenTheTurnIsCancelled() {
        Instant firstToolStartedAt = clock.instant().plusSeconds(1);
        Instant secondToolStartedAt = firstToolStartedAt.plusSeconds(1);
        Instant chatFinishedAt = secondToolStartedAt.plusSeconds(1);
        when(model.answer(any(), anyList())).thenAnswer(invocation -> {
            AdvisorChatExecution execution = invocation.getArgument(0);
            execution.beforeModelCall("context");
            when(clock.instant()).thenReturn(firstToolStartedAt);
            execution.startTool("profile-1", "getAcademicProfile", "{}", "Đang tra cứu hồ sơ");
            execution.recordToolCallStarted("getAcademicProfile");
            execution.completeTool("profile-1", "getAcademicProfile");

            when(clock.instant()).thenReturn(secondToolStartedAt);
            execution.startTool("profile-2", "getAcademicProfile", "{}", "Đang tra cứu hồ sơ");
            execution.recordToolCallStarted("getAcademicProfile");

            when(clock.instant()).thenReturn(chatFinishedAt);
            execution.cancel("USER_REQUEST");
            return "Kết quả đến muộn.";
        });

        var execution = start(request());
        workers.removeFirst().run();

        var eventCaptor = ArgumentCaptor.forClass(TelemetryEvent.class);
        verify(telemetryEvents, times(3)).publishEvent(eventCaptor.capture());
        var publishedEvents = eventCaptor.getAllValues();
        assertThat(publishedEvents).extracting(TelemetryEvent::eventId).doesNotHaveDuplicates();
        assertThat(publishedEvents)
                .extracting(TelemetryEvent::traceId)
                .containsOnly(execution.getRequestId().toString());
        assertThat(publishedEvents).extracting(TelemetryEvent::schemaVersion).containsOnly(1);

        var usageEvent = publishedEvents.stream()
                .filter(event -> event.eventType().equals("ai.usage"))
                .findFirst()
                .orElseThrow();
        assertThat(usageEvent.eventId()).isEqualTo(execution.getRequestId());
        assertThat(usageEvent.occurredAt()).isEqualTo(chatFinishedAt);
        assertThat(usageEvent.payload().get("status")).isEqualTo("CANCELLED");

        var toolEvents = publishedEvents.stream()
                .filter(event -> event.eventType().equals("ai.tool_call"))
                .toList();
        assertThat(toolEvents)
                .extracting(TelemetryEvent::occurredAt)
                .containsExactly(firstToolStartedAt, secondToolStartedAt);
        toolEvents.forEach(event -> assertThat(event.payload()).isEqualTo(Map.of("toolName", "getAcademicProfile")));
    }

    @Test
    void keepsMeasuredUsageWhenDeadlineStopsTheNextModelCall() {
        when(model.answer(any(), anyList())).thenAnswer(invocation -> {
            AdvisorChatExecution execution = invocation.getArgument(0);
            execution.beforeModelCall("context");
            execution.recordModelUsage(new ModelUsage(24, 5, Duration.ofMillis(900), Duration.ofMillis(400)));
            execution.beforeModelCall("context");
            execution.limit(AdvisorChatExecution.DEADLINE_STOP_REASON);
            return "Kết quả đến sau hạn.";
        });

        var execution = start(request());
        workers.removeFirst().run();

        var payload = captureUsageEvent().payload();
        assertThat(execution.getStatus().state()).isEqualTo(AdvisorRequestState.LIMIT_REACHED);
        assertThat(payload.get("status")).isEqualTo("TIMEOUT");
        assertThat(payload.get("errorMessage")).isEqualTo("DEADLINE");
        assertThat(payload.get("promptTokens")).isEqualTo(24L);
        assertThat(payload.get("completionTokens")).isEqualTo(5L);
        assertThat(payload).doesNotContainKey("tokensPerSecond");
        assertThat(((Map<?, ?>) payload.get("extra")).get("usageIncomplete")).isEqualTo(true);
    }

    @Test
    void publishesTimeoutWithoutStudentCodeOrUsageWhenTheyAreUnavailable() {
        when(peopleAcademic.findStudentCodeByUserId(7L)).thenReturn(Optional.empty());
        when(model.answer(any(), anyList())).thenAnswer(invocation -> {
            AdvisorChatExecution execution = invocation.getArgument(0);
            execution.beforeModelCall("context");
            execution.recordModelTimeout();
            throw new AiAssistantException(ErrorCode.AI_SERVICE_UNAVAILABLE);
        });

        var execution = start(request());
        workers.removeFirst().run();

        var payload = captureUsageEvent().payload();
        assertThat(execution.getStatus().state()).isEqualTo(AdvisorRequestState.FAILED);
        assertThat(payload.get("status")).isEqualTo("TIMEOUT");
        assertThat(payload.get("errorMessage")).isEqualTo("MODEL_TIMEOUT");
        assertThat(payload)
                .doesNotContainKeys(
                        "userId",
                        "promptTokens",
                        "completionTokens",
                        "totalDurationMs",
                        "evalDurationMs",
                        "tokensPerSecond");
        assertThat(((Map<?, ?>) payload.get("extra")).get("usageIncomplete")).isEqualTo(true);
    }

    @Test
    void keepsSuccessfulChatAndReleasesWorkerCapacityIfRecordingUsageFails() {
        when(model.answer(any(), anyList())).thenAnswer(invocation -> {
            AdvisorChatExecution execution = invocation.getArgument(0);
            execution.beforeModelCall("context");
            return "Xin chào";
        });
        doThrow(new IllegalStateException("Không lưu được outbox"))
                .when(telemetryEvents)
                .publishEvent(any(TelemetryEvent.class));

        var execution = start(request());
        workers.removeFirst().run();

        assertThat(execution.getStatus().state()).isEqualTo(AdvisorRequestState.COMPLETED);
        assertThat(events).contains("agent.completed");
        assertThat(capacity.availablePermits()).isEqualTo(settings.getMaximumConcurrentRequests());
        captureUsageEvent();
    }

    @Test
    void executionCapturesTheSelectedModelAndExplicitThinkingValue() {
        settings.setThinkDefault(true);
        when(modelCatalog.findChatModel("qwen3:4b")).thenReturn(Optional.of(new ChatModelResponse("qwen3:4b", true)));
        var request = request();
        request.setModel("qwen3:4b");
        request.setThink(false);

        var execution = service.prepareChat(principal, request);

        assertThat(execution.getChatModel()).isEqualTo("qwen3:4b");
        assertThat(execution.isThinkingEnabled()).isFalse();
    }

    @Test
    void rejectsUnavailableModelAndUnsupportedThinkingBeforeTakingCapacity() {
        var request = request();
        request.setModel("bge-m3");
        assertThatThrownBy(() -> service.prepareChat(principal, request))
                .isInstanceOfSatisfying(AiAssistantException.class, exception -> {
                    assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
                    assertThat(exception.getFieldErrors().getFirst().getField()).isEqualTo("model");
                });

        request.setModel("local-chat");
        request.setThink(true);
        when(modelCatalog.findChatModel("local-chat"))
                .thenReturn(Optional.of(new ChatModelResponse("local-chat", false)));
        assertThatThrownBy(() -> service.prepareChat(principal, request))
                .isInstanceOfSatisfying(AiAssistantException.class, exception -> {
                    assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_ERROR);
                    assertThat(exception.getFieldErrors().getFirst().getField()).isEqualTo("think");
                });

        verifyNoInteractions(limiter, executor);
        var defaultExecution = service.prepareChat(principal, request());
        assertThat(defaultExecution.getChatModel()).isEqualTo("qwen3:8b");
        assertThat(defaultExecution.isThinkingEnabled()).isFalse();
    }

    @Test
    void studentCannotReadOrCancelAnotherStudentsRequest() {
        var execution = service.prepareChat(principal, request());
        var other = Jwt.withTokenValue("other")
                .header("alg", "HS256")
                .claim("uid", 8L)
                .build();
        assertNotFound(() -> service.findRequestStatus(other, execution.getRequestId()));
        assertNotFound(() -> service.cancelRequest(other, execution.getRequestId()));
        assertNotFound(() -> service.findRequestStatus(principal, UUID.randomUUID()));
        assertThat(service.findRequestStatus(principal, execution.getRequestId())
                        .state())
                .isEqualTo(AdvisorRequestState.RUNNING);
    }

    @Test
    void repeatedRequestAndConcurrentTurnDoNotStartAnotherModelOrConsumeRateAgain() {
        var request = request();
        var execution = service.prepareChat(principal, request);
        assertThatThrownBy(() -> service.prepareChat(principal, request))
                .isInstanceOfSatisfying(AiAssistantException.class, failure -> {
                    assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.AI_CHAT_REQUEST_CONFLICT);
                    assertThat(failure.getFieldErrors().getFirst().getMessage())
                            .isEqualTo(execution.getRequestId().toString());
                });
        assertThatThrownBy(() -> service.prepareChat(principal, request())).isInstanceOf(AiAssistantException.class);
        verify(limiter, times(1)).consumeQuestionAllowance(7L);
        verifyNoInteractions(model, executor);
    }

    @Test
    void cancellationBeforeWorkerStartsPreventsModelAndHistoryAndReleasesCapacityWhenWorkerExits() {
        var execution = start(request());
        assertThat(service.cancelRequest(principal, execution.getRequestId()).state())
                .isEqualTo(AdvisorRequestState.CANCELLED);
        workers.removeFirst().run();
        verifyNoInteractions(model);
        verify(history, never()).recordExchange(any(), any(), anyString(), anyString(), anyList());
        assertThat(events).containsExactly("agent.started", "agent.cancelled");
        assertThat(service.prepareChat(principal, request())).isNotNull();
    }

    @Test
    void resultArrivingAfterCancellationDoesNotBecomeSuccessfulHistory() {
        when(model.answer(any(), anyList())).thenAnswer(invocation -> {
            AdvisorChatExecution execution = invocation.getArgument(0);
            execution.beforeModelCall("context");
            execution.cancel("USER_REQUEST");
            execution.recordModelUsage(new ModelUsage(17, 4, null, null));
            return "Kết quả đến muộn.";
        });
        var execution = start(request());
        workers.removeFirst().run();
        assertThat(execution.getStatus().state()).isEqualTo(AdvisorRequestState.CANCELLED);
        verify(history, never()).recordExchange(any(), any(), anyString(), anyString(), anyList());
        assertThat(events).containsExactly("agent.started", "agent.cancelled");
        var payload = captureUsageEvent().payload();
        assertThat(payload.get("status")).isEqualTo("CANCELLED");
        assertThat(payload.get("promptTokens")).isEqualTo(17L);
    }

    @Test
    void deletedSessionStopsCompletionWithoutPublishingAnAnswer() {
        var chatRequest = request();
        chatRequest.setSessionId("3");
        when(history.loadConversation(7L, "3"))
                .thenReturn(new ChatHistoryService.ConversationContext(3L, 11L, List.of()));
        when(model.answer(any(), anyList())).thenReturn("Xin chào");
        when(history.recordExchange(eq(principal), any(), anyString(), anyString(), anyList()))
                .thenThrow(new AiAssistantException(ErrorCode.CHAT_SESSION_NOT_FOUND));

        var execution = start(chatRequest);
        workers.removeFirst().run();

        var status = service.findRequestStatus(principal, execution.getRequestId());
        assertThat(status.state()).isEqualTo(AdvisorRequestState.FAILED);
        assertThat(status.errorCode()).isEqualTo(4602);
        assertThat(status.response()).isNull();
        assertThat(events).containsExactly("agent.started", "agent.verifying", "agent.error");
        assertThat(capacity.availablePermits()).isEqualTo(settings.getMaximumConcurrentRequests());
    }

    @Test
    void verifiedProfileReplacesInventedNumbersAndKeepsMissingHistoryDistinctFromZero() {
        when(model.answer(any(), anyList())).thenAnswer(invocation -> {
            AdvisorChatExecution execution = invocation.getArgument(0);
            execution.recordAcademicProfile(new AdvisorAcademicProfileResponse(
                    null,
                    null,
                    null,
                    BigDecimal.ZERO,
                    null,
                    120,
                    18,
                    BigDecimal.ZERO,
                    new BigDecimal("3.50"),
                    6,
                    1,
                    false,
                    "Chưa đủ lịch sử",
                    LocalDateTime.now(clock)));
            return "GPA của bạn là 9.99, đã có 999 tín chỉ.";
        });
        var execution = start(request());
        workers.removeFirst().run();
        assertThat(execution.getStatus().state()).isEqualTo(AdvisorRequestState.COMPLETED);
        assertThat(execution.getStatus().response().getContent())
                .contains(
                        "GPA tích lũy: chưa đủ dữ liệu",
                        "GPA kỳ hiện tại: 0",
                        "Mục tiêu GPA tốt nghiệp đã lưu: 0",
                        "Mục tiêu GPA kỳ mặc định đã lưu: 3,50");
        assertThat(execution.getStatus().response().getContent()).doesNotContain("9.99", "999");
        assertThat(events)
                .containsSubsequence(
                        "agent.verifying", "ui.component", "context.updated", "text.delta", "agent.completed");
        assertThat(events.getLast()).isEqualTo("agent.completed");
    }

    @Test
    void knowledgeAnswerCanOnlySaveCitationsFromToolsActuallyExecutedInThisTurn() {
        var chunk = new KnowledgeChunkPort.RetrievedChunk(
                21L, 3L, "Quy chế", null, "Nội dung", 10, 0.9, LocalDate.of(2026, 1, 1));
        when(model.answer(any(), anyList())).thenAnswer(invocation -> {
            AdvisorChatExecution execution = invocation.getArgument(0);
            execution.recordKnowledgeChunks(List.of(chunk));
            return "Theo quy chế [K21].";
        });
        start(request());
        workers.removeFirst().run();
        verify(history)
                .recordExchange(eq(principal), any(), eq("Học vụ?"), eq("Theo quy chế [K21]."), eq(List.of(chunk)));
    }

    @Test
    void modelAndHistoryReceiveOnlyTheNormalizedRedactedQuestion() {
        var request = request();
        request.setMessage("  Quy chế   cho email sinhvien@example.com, CCCD 012345678901?  ");
        when(model.answer(any(), anyList())).thenReturn("Xin chào");
        var execution = start(request);

        workers.removeFirst().run();

        String redactedQuestion = "Quy chế cho email [đã ẩn email], CCCD [đã ẩn định danh]?";
        assertThat(execution.getQuestion()).isEqualTo(redactedQuestion);
        verify(model).answer(eq(execution), anyList());
        verify(history).recordExchange(eq(principal), any(), eq(redactedQuestion), anyString(), anyList());
    }

    @Test
    void emptyKnowledgeRetrievalSavesFallbackWithoutCitations() {
        when(model.answer(any(), anyList())).thenAnswer(invocation -> {
            AdvisorChatExecution execution = invocation.getArgument(0);
            execution.startTool("k1", "searchAcademicKnowledge", "{\"query\":\"Quy chế học lại?\"}", "Đang tra cứu");
            execution.recordKnowledgeChunks(List.of());
            execution.completeTool("k1", "searchAcademicKnowledge");
            return "Không tìm thấy nguồn phù hợp.";
        });
        var execution = start(request());

        workers.removeFirst().run();

        assertThat(execution.getStatus().state()).isEqualTo(AdvisorRequestState.COMPLETED);
        assertThat(execution.getStatus().response().getContent()).isEqualTo(ragSettings.getFallbackMessage());
        verify(history)
                .recordExchange(eq(principal), any(), anyString(), eq(ragSettings.getFallbackMessage()), eq(List.of()));
    }

    @Test
    void fabricatedKnowledgeReferencesUseFallbackWithoutSavingUnverifiedReferences() {
        var retrievedChunk = new KnowledgeChunkPort.RetrievedChunk(
                21L, 3L, "Quy chế", null, "Nội dung", 10, 0.9, LocalDate.of(2026, 1, 1));
        when(model.answer(any(), anyList())).thenAnswer(invocation -> {
            AdvisorChatExecution execution = invocation.getArgument(0);
            execution.startTool("k1", "searchAcademicKnowledge", "{\"query\":\"Quy chế học lại?\"}", "Đang tra cứu");
            execution.recordKnowledgeChunks(List.of(retrievedChunk));
            execution.completeTool("k1", "searchAcademicKnowledge");
            return "Theo quy chế [K999].";
        });
        var execution = start(request());

        workers.removeFirst().run();

        assertThat(execution.getStatus().state()).isEqualTo(AdvisorRequestState.COMPLETED);
        assertThat(execution.getStatus().response().getContent()).isEqualTo(ragSettings.getFallbackMessage());
        verify(history)
                .recordExchange(eq(principal), any(), anyString(), eq(ragSettings.getFallbackMessage()), eq(List.of()));
    }

    @Test
    void noToolCannotInventPersonalAcademicFacts() {
        when(model.answer(any(), anyList())).thenReturn("Bạn đã tốt nghiệp loại Giỏi.");
        var execution = start(request());
        workers.removeFirst().run();
        assertThat(execution.getStatus().response().getContent()).contains("Hiện tôi hỗ trợ");
        assertThat(execution.getStatus().response().getContent()).doesNotContain("đã tốt nghiệp");
    }

    @Test
    void foreignConversationIsRejectedBeforeAnyStreamOrModelStarts() {
        var request = request();
        request.setSessionId("999");
        when(history.loadConversation(7L, "999")).thenThrow(new AiAssistantException(ErrorCode.CHAT_SESSION_NOT_FOUND));
        assertThatThrownBy(() -> service.prepareChat(principal, request)).isInstanceOf(AiAssistantException.class);
        verifyNoInteractions(model, executor, scheduler, limiter);
    }

    @Test
    void unauthenticatedServiceCallDoesNotRelyOnSecurityFilter() {
        assertThatThrownBy(() -> service.prepareChat(null, request()))
                .isInstanceOfSatisfying(AiAssistantException.class, failure -> assertThat(failure.getErrorCode())
                        .isEqualTo(ErrorCode.UNAUTHENTICATED));
        verifyNoInteractions(history, model);
    }

    @Test
    void concurrencyIsBoundedAndAnOldCancelledWorkerStillHoldsItsSlotUntilItActuallyStops() {
        settings.setMaximumConcurrentRequests(1);
        var execution = start(request());
        service.cancelRequest(principal, execution.getRequestId());
        var other = Jwt.withTokenValue("other")
                .header("alg", "HS256")
                .claim("uid", 8L)
                .build();
        assertThatThrownBy(() -> service.prepareChat(other, request()))
                .isInstanceOfSatisfying(AiAssistantException.class, failure -> assertThat(failure.getErrorCode())
                        .isEqualTo(ErrorCode.AI_ADVISOR_CAPACITY_EXCEEDED));
        workers.removeFirst().run();
        assertThat(service.prepareChat(other, request())).isNotNull();
    }

    @Test
    void completedRuntimeRequestsExpireInsteadOfAccumulatingWithoutBound() {
        when(model.answer(any(), anyList())).thenReturn("Xin chào");
        var execution = start(request());
        workers.removeFirst().run();
        when(clock.instant()).thenReturn(Instant.parse("2026-11-25T17:11:00Z"));
        assertNotFound(() -> service.findRequestStatus(principal, execution.getRequestId()));
    }

    private TelemetryEvent captureUsageEvent() {
        var event = ArgumentCaptor.forClass(TelemetryEvent.class);
        verify(telemetryEvents).publishEvent(event.capture());
        return event.getValue();
    }

    private AdvisorChatExecution start(AdvisorChatRequest request) {
        var execution = service.prepareChat(principal, request);
        execution.connect((name, envelope) -> events.add(name), () -> {});
        service.startChat(execution);
        return execution;
    }

    @Test
    void popupWorkReservesSharedCapacityBeforeChatOpensItsStream() {
        capacity.acquireUninterruptibly(settings.getMaximumConcurrentRequests());
        assertThatThrownBy(() -> service.prepareChat(principal, request()))
                .isInstanceOfSatisfying(AiAssistantException.class, exception -> assertThat(exception.getErrorCode())
                        .isEqualTo(ErrorCode.AI_ADVISOR_CAPACITY_EXCEEDED));
        verifyNoInteractions(model, limiter, executor);
    }

    private AdvisorChatRequest request() {
        var request = new AdvisorChatRequest();
        request.setClientRequestId(UUID.randomUUID());
        request.setMessage("Học vụ?");
        return request;
    }

    @Test
    void failedGpaAttemptDoesNotFallBackToAProfileAnswerOrAnEarlierGpaSolution() {
        when(model.answer(any(), anyList())).thenAnswer(invocation -> {
            AdvisorChatExecution execution = invocation.getArgument(0);
            execution.recordAcademicProfile(new AdvisorAcademicProfileResponse(
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    0,
                    0,
                    false,
                    "Thiếu lịch sử",
                    LocalDateTime.now(clock)));
            execution.beginGpaGoalSearch();
            return "GPA mới chắc chắn đạt mục tiêu.";
        });
        var execution = start(request());
        workers.removeFirst().run();
        assertThat(execution.getStatus().response().getContent())
                .contains("Chưa thể xác minh phương án GPA")
                .doesNotContain("GPA tích lũy:", "chắc chắn đạt");
        assertThat(execution.getStatus().response().getPayload().gpaGoal()).isNull();
    }

    private void assertNotFound(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(AiAssistantException.class, failure -> assertThat(failure.getErrorCode())
                        .isEqualTo(ErrorCode.AI_CHAT_REQUEST_NOT_FOUND));
    }

    @Test
    void gpaGoalIsRenderedAndSavedInsteadOfBeingReplacedByTheProfileTemplate() {
        when(model.answer(any(), anyList())).thenAnswer(invocation -> {
            AdvisorChatExecution execution = invocation.getArgument(0);
            execution.recordAcademicProfile(new AdvisorAcademicProfileResponse(
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    0,
                    0,
                    false,
                    "Thiếu lịch sử",
                    LocalDateTime.now(clock)));
            execution.recordGpaGoal(GpaGoalResponse.builder()
                    .status(GpaGoalStatus.INFEASIBLE)
                    .snapshot(GpaSimulationSnapshotResponse.builder()
                            .semesterTargetGpa(new BigDecimal("3.50"))
                            .semester(SemesterResponse.builder()
                                    .id(2L)
                                    .semesterName("Kỳ hiện tại")
                                    .build())
                            .build())
                    .conditions(List.of())
                    .pendingConditions(List.of())
                    .maximumPossibleSemesterGpa(new BigDecimal("3.33"))
                    .calculatedAt(LocalDateTime.now(clock))
                    .message("Không thể đạt với các điều kiện hiện tại.")
                    .build());
            return "GPA chắc chắn 9.99!";
        });
        var execution = start(request());
        workers.removeFirst().run();
        assertThat(execution.getStatus().state()).isEqualTo(AdvisorRequestState.COMPLETED);
        assertThat(execution.getStatus().response().getContent())
                .contains("Không thể đạt", "3,50", "3,33")
                .doesNotContain("GPA tích lũy:", "9.99");
        assertThat(execution.getStatus().response().getPayload().gpaGoal()).isNotNull();
        assertThat(events).contains("ui.component", "context.updated");
    }

    @Test
    void aClarificationAfterAProfileReadIsNotHiddenOrDiscardedFromTypedHistory() {
        when(model.answer(any(), anyList())).thenAnswer(invocation -> {
            AdvisorChatExecution execution = invocation.getArgument(0);
            execution.recordAcademicProfile(new AdvisorAcademicProfileResponse(
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    0,
                    0,
                    false,
                    "Thiếu lịch sử",
                    LocalDateTime.now(clock)));
            return "Bạn muốn đúng B hay từ B trở lên?";
        });
        var execution = start(request());
        workers.removeFirst().run();
        assertThat(execution.getStatus().response().getContent()).isEqualTo("Bạn muốn đúng B hay từ B trở lên?");
        assertThat(execution.getStatus().response().getPayload().clarification())
                .isTrue();
    }

    @Test
    void combinedAcademicToolsRenderVerifiedPathsAndExamScoresWithoutModelNumbersOrProfileReplacement() {
        var source = new SubjectReferenceResponse(1L, "GT1", "Giải tích 1");
        var direct = new SubjectReferenceResponse(2L, "GT2", "Giải tích 2");
        var indirect = new SubjectReferenceResponse(3L, "PTVP", "Phương trình vi phân");
        var prerequisites = PrerequisiteImpactResponse.builder()
                .status(PrerequisiteAnalysisStatus.COMPLETED)
                .scope(PrerequisiteAnalysisScope.COURSE_IMPACT)
                .historyComplete(true)
                .graphComplete(true)
                .courseReferences(List.of("GT1"))
                .pendingCourseReferences(List.of())
                .courses(List.of(new CourseImpactResponse(
                        10L,
                        source,
                        true,
                        false,
                        false,
                        AcademicRequirementStatus.SATISFIED,
                        List.of(),
                        true,
                        AcademicRequirementStatus.BLOCKED,
                        List.of(new DependencyImpactResponse(
                                direct, List.of(source, direct), AcademicRequirementStatus.BLOCKED)),
                        List.of(new DependencyImpactResponse(
                                indirect, List.of(source, direct, indirect), AcademicRequirementStatus.BLOCKED)))))
                .calculatedAt(LocalDateTime.now(clock))
                .message("Mỗi môn được xét độc lập.")
                .build();
        var exam = MinimumExamScoreResponse.builder()
                .status(MinimumExamScoreStatus.SOLVED)
                .subjectName("Giải tích 1")
                .componentScore1(new BigDecimal("8"))
                .componentScore2(new BigDecimal("7"))
                .targetGradeLetter("A")
                .processScore(new BigDecimal("7.3"))
                .minimumExamScore(new BigDecimal("8.943"))
                .minimumExamScoreTwoDecimals(new BigDecimal("8.95"))
                .achievedCourseScore10(new BigDecimal("8.5"))
                .achievedGradeLetter("A")
                .calculatedAt(LocalDateTime.now(clock))
                .message("Đã xác minh theo policy Enrollment.")
                .build();
        when(model.answer(any(), anyList())).thenAnswer(invocation -> {
            AdvisorChatExecution execution = invocation.getArgument(0);
            execution.recordPrerequisiteImpact(prerequisites);
            execution.recordExamScore(exam);
            return "Chỉ cần thi 1.23 và môn này rất dễ.";
        });

        var execution = start(request());
        workers.removeFirst().run();

        var response = execution.getStatus().response();
        assertThat(response.getContent())
                .contains(
                        "Trực tiếp: GT1 → GT2",
                        "Gián tiếp: GT1 → GT2 → PTVP",
                        "8,943",
                        "8,95",
                        "7,3",
                        "không thay đổi điểm thật")
                .doesNotContain("1.23", "rất dễ", "GPA tích lũy:");
        assertThat(response.getPayload().schemaVersion()).isEqualTo(3);
        assertThat(response.getPayload().prerequisiteImpact()).isSameAs(prerequisites);
        assertThat(response.getPayload().examScore()).isSameAs(exam);
        assertThat(response.getCitations()).isEmpty();
        assertThat(events)
                .containsSubsequence(
                        "ui.component",
                        "context.updated",
                        "ui.component",
                        "context.updated",
                        "text.delta",
                        "agent.completed");
    }

    @Test
    void examScoreTableIsIncludedInTheCompletedChatAndUsesOnlyVerifiedThresholds() {
        var exam = MinimumExamScoreResponse.builder()
                .status(MinimumExamScoreStatus.SOLVED)
                .componentScore1(new BigDecimal("8"))
                .componentScore2(new BigDecimal("7"))
                .processScore(new BigDecimal("7.3"))
                .gradeThresholds(List.of(
                        new GradeThresholdResponse("A+", new BigDecimal("9.5"), false, null, null),
                        new GradeThresholdResponse(
                                "A", new BigDecimal("8.5"), true, new BigDecimal("8.943"), new BigDecimal("8.95"))))
                .calculatedAt(LocalDateTime.now(clock))
                .message("Điểm thi tối thiểu.")
                .build();
        when(model.answer(any(), anyList())).thenAnswer(invocation -> {
            AdvisorChatExecution execution = invocation.getArgument(0);
            execution.recordExamScore(exam);
            return "Chỉ cần thi 1.23.";
        });

        var execution = start(request());
        workers.removeFirst().run();

        var response = execution.getStatus().response();
        assertThat(response.getContent())
                .contains("7,3", "A: 8,95", "A+: Chưa thể đạt kể cả khi thi 10")
                .doesNotContain("1.23", "chưa điền tên môn");
        assertThat(response.getPayload().examScore().gradeThresholds())
                .containsExactlyElementsOf(exam.gradeThresholds());
        assertThat(events).containsSubsequence("ui.component", "text.delta", "agent.completed");
    }

    @ParameterizedTest
    @CsvSource({
        "Hãy ưu tiên hoàn thành môn chưa đạt và theo dõi các kỳ đã đủ điểm., true",
        "Bạn có GPA 9.99 và chắc chắn tốt nghiệp., false"
    })
    void progressAndGraduationKeepVerifiedFactsAndOnlyAttachQualitativeModelText(
            String modelAnswerText, boolean includesComment) {
        var progress = new AcademicProgressResponse(
                true,
                "Phạm vi lịch sử",
                new BigDecimal("2.75"),
                60,
                120,
                60,
                3,
                1,
                new BigDecimal("0.20"),
                List.of(),
                List.of(),
                LocalDateTime.now(clock),
                "Đọc kết quả thật.");
        var graduation = GraduationGoalResponse.builder()
                .status(GraduationGoalStatus.ANALYZED)
                .curriculumId(5L)
                .targetGpa(new BigDecimal("3.20"))
                .cumulativeGpa(new BigDecimal("2.75"))
                .electiveCourseReferences(List.of())
                .pendingElectiveCourseReferences(List.of())
                .availableElectiveCourses(List.of())
                .remainingCourses(List.of())
                .remainingCredits(60)
                .projectedGradedCredits(120)
                .requiredAverageGrade4(new BigDecimal("3.64"))
                .maximumPossibleGpa(new BigDecimal("3.38"))
                .maximumGrade4(new BigDecimal("4"))
                .scopeNotice("Chỉ xét GPA trong kế hoạch.")
                .message("Đã xác minh cận.")
                .calculatedAt(LocalDateTime.now(clock))
                .build();
        when(model.answer(any(), anyList())).thenAnswer(invocation -> {
            AdvisorChatExecution execution = invocation.getArgument(0);
            execution.recordAcademicProgress(progress);
            execution.recordGraduationGoal(graduation);
            return modelAnswerText;
        });
        var execution = start(request());
        workers.removeFirst().run();
        var response = execution.getStatus().response();
        assertThat(response.getContent()).contains("2,75", "3,64").doesNotContain("9.99", "chắc chắn tốt nghiệp");
        assertThat(response.getContent().contains("Nhận xét tư vấn: " + modelAnswerText))
                .isEqualTo(includesComment);
        assertThat(response.getPayload().academicProgress()).isSameAs(progress);
        assertThat(response.getPayload().graduationGoal()).isSameAs(graduation);
        assertThat(response.getPayload().schemaVersion()).isEqualTo(3);
        assertThat(events)
                .containsSubsequence(
                        "ui.component",
                        "context.updated",
                        "ui.component",
                        "context.updated",
                        "text.delta",
                        "agent.completed");
    }

    @Test
    void failedNewProgressAndGraduationCallsCannotReplayEarlierPayloadOrUnverifiedComment() {
        when(model.answer(any(), anyList())).thenAnswer(invocation -> {
            AdvisorChatExecution execution = invocation.getArgument(0);
            execution.recordGraduationGoal(GraduationGoalResponse.builder()
                    .maximumPossibleGpa(new BigDecimal("4"))
                    .build());
            execution.beginGraduationGoalAnalysis();
            execution.beginAcademicProgressQuery();
            return "Bạn đã đủ điều kiện tốt nghiệp. GPA là 4.00.";
        });
        var execution = start(request());
        workers.removeFirst().run();
        assertThat(execution.getStatus().response().getContent())
                .contains("Chưa thể xác minh diễn biến", "Chưa thể xác minh mục tiêu")
                .doesNotContain("đã đủ điều kiện", "4.00");
        assertThat(execution.getStatus().response().getPayload().graduationGoal())
                .isNull();
    }

    @Test
    void examClarificationComesFromTheServiceAndIsRetainedWithoutRagCitations() {
        var clarification = MinimumExamScoreResponse.builder()
                .status(MinimumExamScoreStatus.NEEDS_CLARIFICATION)
                .subjectName("Giải tích 1")
                .componentScore1(new BigDecimal("8"))
                .targetGradeLetter("A")
                .message("Bạn cần bổ sung điểm TP2.")
                .calculatedAt(LocalDateTime.now(clock))
                .build();
        when(model.answer(any(), anyList())).thenAnswer(invocation -> {
            AdvisorChatExecution execution = invocation.getArgument(0);
            execution.recordExamScore(clarification);
            return "Coi TP2 bằng 0.";
        });

        var execution = start(request());
        workers.removeFirst().run();

        assertThat(execution.getStatus().response().getPayload().clarification())
                .isTrue();
        assertThat(execution.getStatus().response().getPayload().examScore()).isSameAs(clarification);
        assertThat(execution.getStatus().response().getContent())
                .contains("bổ sung điểm TP2")
                .doesNotContain("Coi TP2 bằng 0");
    }

    @Test
    void failedNewToolAttemptsCannotUseAnOldResultOrAModelClaimAsTheCurrentAnswer() {
        when(model.answer(any(), anyList())).thenAnswer(invocation -> {
            AdvisorChatExecution execution = invocation.getArgument(0);
            execution.beginPrerequisiteAnalysis();
            execution.beginExamScoreCalculation();
            return "Thi 9.99 sẽ đạt và không có môn bị ảnh hưởng.";
        });

        var execution = start(request());
        workers.removeFirst().run();

        assertThat(execution.getStatus().response().getContent())
                .contains("Chưa thể xác minh phân tích tiên quyết", "Chưa thể xác minh điểm thi tối thiểu")
                .doesNotContain("9.99", "không có môn bị ảnh hưởng");
        assertThat(execution.getStatus().response().getPayload().examScore()).isNull();
        assertThat(execution.getStatus().response().getPayload().prerequisiteImpact())
                .isNull();
    }
}
