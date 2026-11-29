package com.eduhub.edu_hub.aiassistant.infrastructure.config;

import com.eduhub.edu_hub.aiassistant.application.exception.AiAssistantConfigurationException;
import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import java.util.concurrent.Semaphore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.google.genai.embedding.GoogleGenAiEmbeddingConnectionDetails;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.*;

@Configuration
@EnableScheduling
@EnableConfigurationProperties({AiRagProperties.class, AiAdvisorProperties.class})
@Slf4j
public class AiConfiguration {
    private static final String GOOGLE_GENAI_API_KEY_PROPERTY = "spring.ai.google.genai.api-key";

    @Bean
    Semaphore aiAdvisorCapacity(AiAdvisorProperties properties) {
        return new Semaphore(properties.getMaximumConcurrentRequests());
    }

    @Bean(destroyMethod = "close")
    Client googleGenAiClient(Environment environment, AiRagProperties properties) {
        String apiKey;
        try {
            // Environment resolve cả tham chiếu GOOGLE_API_KEY từ YAML trước khi truyền khóa cho SDK.
            apiKey = environment.getProperty(GOOGLE_GENAI_API_KEY_PROPERTY);
        } catch (IllegalArgumentException exception) {
            // Lỗi resolve có thể kèm giá trị cấu hình; không đưa nguyên nhân gốc chứa khóa vào log khởi động.
            throw new AiAssistantConfigurationException(
                    "Không resolve được cấu hình " + GOOGLE_GENAI_API_KEY_PROPERTY + "; kiểm tra GOOGLE_API_KEY");
        }
        if (apiKey == null || apiKey.isBlank()) {
            throw new AiAssistantConfigurationException("Thiếu cấu hình GOOGLE_API_KEY cho dịch vụ AI");
        }
        return Client.builder()
                .apiKey(apiKey)
                .httpOptions(HttpOptions.builder()
                        .timeout(Math.toIntExact(properties.getRequestTimeout().toMillis()))
                        .retryOptions(HttpRetryOptions.builder().attempts(1).build())
                        .build())
                .build();
    }

    @Bean
    GoogleGenAiEmbeddingConnectionDetails googleGenAiEmbeddingConnectionDetails(Client googleGenAiClient) {
        return GoogleGenAiEmbeddingConnectionDetails.builder()
                .genAiClient(googleGenAiClient)
                .build();
    }

    @Bean
    ThreadPoolTaskExecutor aiAdvisorExecutor(AiAdvisorProperties properties) {
        var executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(properties.getMaximumConcurrentRequests());
        executor.setMaxPoolSize(properties.getMaximumConcurrentRequests());
        executor.setQueueCapacity(0);
        executor.setThreadNamePrefix("ai-advisor-");
        executor.setWaitForTasksToCompleteOnShutdown(false);
        return executor;
    }

    // Scheduler riêng cho deadline/heartbeat, không thay scheduler mặc định của module khác.
    @Bean(defaultCandidate = false)
    ThreadPoolTaskScheduler aiAdvisorLifecycleScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(2);
        scheduler.setThreadNamePrefix("ai-advisor-lifecycle-");
        return scheduler;
    }

    @Bean
    ThreadPoolTaskExecutor knowledgeIngestionExecutor() {
        var executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(0);
        executor.setThreadNamePrefix("knowledge-ingestion-");
        executor.setWaitForTasksToCompleteOnShutdown(false);
        return executor;
    }

    // Scheduler này chỉ phục vụ worker AI, không thay scheduler mặc định của notification/scheduling.
    @Bean(defaultCandidate = false)
    ThreadPoolTaskScheduler knowledgeIngestionScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("knowledge-poll-");
        scheduler.setWaitForTasksToCompleteOnShutdown(false);
        return scheduler;
    }
}
