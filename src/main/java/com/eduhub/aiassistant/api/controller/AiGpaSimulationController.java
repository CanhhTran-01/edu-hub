package com.eduhub.aiassistant.api.controller;

import static com.eduhub.aiassistant.infrastructure.config.AiAdvisorProperties.SSE_COMPLETION_GRACE_PERIOD;

import com.eduhub.academic.api.dto.request.GpaSimulationRequest;
import com.eduhub.academic.api.dto.response.GpaSimulationPreviewResponse;
import com.eduhub.academic.api.dto.response.GpaSimulationSnapshotResponse;
import com.eduhub.aiassistant.api.dto.response.GpaSimulationCommentResponse;
import com.eduhub.aiassistant.application.exception.AiAssistantException;
import com.eduhub.aiassistant.application.service.AiGpaSimulationService;
import com.eduhub.aiassistant.application.service.AiGpaSimulationService.SimulationCommentListener;
import com.eduhub.aiassistant.infrastructure.config.AiAdvisorProperties;
import com.eduhub.shared.common.ApiResponse;
import com.eduhub.shared.common.ApiResponseFactory;
import com.eduhub.shared.exception.ErrorCode;
import jakarta.validation.Valid;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** API What-If độc lập hội thoại, không dùng sessionId hoặc sinh message cho popup. */
@RestController
@RequestMapping("/api/v1/ai/what-if")
public class AiGpaSimulationController {
    private static final Duration HEARTBEAT_INTERVAL = Duration.ofSeconds(10);
    private final AiGpaSimulationService simulationService;
    private final ApiResponseFactory apiResponseFactory;
    private final AiAdvisorProperties properties;
    private final TaskScheduler scheduler;

    public AiGpaSimulationController(
            AiGpaSimulationService simulationService,
            ApiResponseFactory apiResponseFactory,
            AiAdvisorProperties properties,
            @Qualifier("aiAdvisorLifecycleScheduler") TaskScheduler scheduler) {
        this.simulationService = simulationService;
        this.apiResponseFactory = apiResponseFactory;
        this.properties = properties;
        this.scheduler = scheduler;
    }

    @GetMapping("/snapshot")
    public ResponseEntity<ApiResponse<GpaSimulationSnapshotResponse>> findMySnapshot(
            @AuthenticationPrincipal Jwt principal) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(apiResponseFactory.success(simulationService.findMySnapshot(principal)));
    }

    @PostMapping("/preview")
    public ResponseEntity<ApiResponse<GpaSimulationPreviewResponse>> previewMyGpa(
            @AuthenticationPrincipal Jwt principal, @Valid @RequestBody GpaSimulationRequest request) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(apiResponseFactory.success(simulationService.previewMyGpa(principal, request)));
    }

    @PostMapping("/analyze")
    public ResponseEntity<ApiResponse<GpaSimulationCommentResponse>> analyzeMySimulation(
            @AuthenticationPrincipal Jwt principal, @Valid @RequestBody GpaSimulationRequest request) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(apiResponseFactory.success(simulationService.analyzeMySimulation(principal, request)));
    }

    @PostMapping(value = "/analyze/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> streamSimulationComment(
            @AuthenticationPrincipal Jwt principal, @Valid @RequestBody GpaSimulationRequest request) {
        var emitter = new SseEmitter(properties
                .getExecutionTimeout()
                .plus(SSE_COMPLETION_GRACE_PERIOD)
                .toMillis());
        var output = new SimulationCommentEmitter(emitter);
        var task = simulationService.streamMySimulation(principal, request, output);

        // Heartbeat giúp giữ kết nối và phát hiện client đã rời popup trong lúc Ollama chưa trả văn bản.
        try {
            output.attachHeartbeat(scheduler.scheduleWithFixedDelay(
                    () -> output.heartbeat(task),
                    scheduler.getClock().instant().plus(HEARTBEAT_INTERVAL),
                    HEARTBEAT_INTERVAL));
        } catch (RejectedExecutionException exception) {
            output.disconnect(task);
            throw new AiAssistantException(ErrorCode.AI_SERVICE_UNAVAILABLE);
        }
        emitter.onCompletion(() -> output.disconnect(task));
        emitter.onError(exception -> output.disconnect(task));
        emitter.onTimeout(() -> {
            try {
                output.onError(ErrorCode.AI_SERVICE_UNAVAILABLE);
            } finally {
                task.cancel(true);
            }
        });
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_EVENT_STREAM)
                .cacheControl(CacheControl.noStore())
                .header("X-Accel-Buffering", "no")
                .body(emitter);
    }

    private static final class SimulationCommentEmitter implements SimulationCommentListener {
        private final SseEmitter emitter;
        private Future<?> heartbeat;
        private boolean closed;

        private SimulationCommentEmitter(SseEmitter emitter) {
            this.emitter = emitter;
        }

        @Override
        public synchronized void onPreview(GpaSimulationPreviewResponse preview, String summary) {
            sendOpenEvent("simulation.preview", Map.of("preview", preview, "summary", summary));
        }

        @Override
        public synchronized void onText(String text) {
            sendOpenEvent("simulation.delta", Map.of("text", text));
        }

        @Override
        public synchronized void onComplete() {
            finish("simulation.completed", Map.of());
        }

        @Override
        public synchronized void onError(ErrorCode error) {
            finish("simulation.error", Map.of("code", error.getCode(), "message", error.getMessage()));
        }

        private void sendOpenEvent(String eventName, Map<String, ?> payload) {
            if (closed) throw new CancellationException("Luồng nhận xét What-If đã đóng");
            sendEvent(eventName, payload);
        }

        private void finish(String eventName, Map<String, ?> payload) {
            if (closed) return;
            closeStream();
            sendEvent(eventName, payload);
            emitter.complete();
        }

        private void sendEvent(String eventName, Map<String, ?> payload) {
            send(SseEmitter.event().name(eventName).data(payload, MediaType.APPLICATION_JSON));
        }

        private synchronized void attachHeartbeat(Future<?> scheduledHeartbeat) {
            // Worker có thể đã kết thúc trước khi servlet khởi tạo emitter và đăng ký callback hoàn tất.
            if (closed) scheduledHeartbeat.cancel(false);
            else heartbeat = scheduledHeartbeat;
        }

        private synchronized void heartbeat(Future<?> task) {
            if (closed) return;
            try {
                send(SseEmitter.event().comment("heartbeat"));
            } catch (UncheckedIOException | IllegalStateException exception) {
                task.cancel(true);
            }
        }

        private synchronized void disconnect(Future<?> task) {
            if (closed) return;
            closeStream();
            task.cancel(true);
        }

        private void closeStream() {
            closed = true;
            if (heartbeat != null) heartbeat.cancel(false);
        }

        private void send(SseEmitter.SseEventBuilder event) {
            try {
                emitter.send(event);
            } catch (IOException exception) {
                closeStream();
                throw new UncheckedIOException(exception);
            } catch (IllegalStateException exception) {
                closeStream();
                throw exception;
            }
        }
    }
}
