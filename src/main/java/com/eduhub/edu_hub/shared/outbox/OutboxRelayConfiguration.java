package com.eduhub.edu_hub.shared.outbox;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.client.RestClient;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "telemetry.outbox", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(OutboxRelayConfiguration.RelaySettings.class)
public class OutboxRelayConfiguration {
    private static final Set<String> LOOPBACK_HOSTS = Set.of("localhost", "127.0.0.1", "[::1]");

    @Bean
    OutboxRelayScheduler outboxRelayScheduler(
            OutboxEventRepository repository,
            PlatformTransactionManager transactionManager,
            Clock clock,
            RelaySettings settings,
            @Qualifier("outboxTelemetryClient") RestClient telemetryClient) {
        return new OutboxRelayScheduler(repository, transactionManager, clock, settings, telemetryClient);
    }

    @Bean(defaultCandidate = false)
    public static RestClient outboxTelemetryClient(
            RelaySettings settings, @Value("${telemetry.outbox.api-key:}") String apiKey) {
        if (apiKey.isBlank() || apiKey.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("TELEMETRY_API_KEY phải là một giá trị header hợp lệ");
        }
        var httpClient = HttpClient.newBuilder()
                .connectTimeout(settings.connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        var requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(settings.readTimeout());
        return RestClient.builder()
                .requestFactory(requestFactory)
                .baseUrl(settings.baseUrl().toString())
                .defaultHeader("X-API-Key", apiKey)
                .build();
    }

    // Relay gọi HTTP đồng bộ trên scheduler riêng để lịch gửi mail và vòng đời lớp tiếp tục chạy.
    @Bean(defaultCandidate = false)
    static ThreadPoolTaskScheduler outboxRelayTaskScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("telemetry-outbox-");
        return scheduler;
    }

    @Validated
    @ConfigurationProperties(prefix = "telemetry.outbox")
    public record RelaySettings(
            @NotNull URI baseUrl,
            @NotNull Duration connectTimeout,
            @NotNull Duration readTimeout,
            @Positive int batchSize,
            @Positive int maxAttempts,
            @NotEmpty List<@NotNull Duration> retryDelays) {

        @AssertTrue(message = "TELEMETRY_BASE_URL phải là HTTPS hoặc HTTP nội bộ qua địa chỉ loopback")
        public boolean isBaseUrlSupported() {
            if (baseUrl == null
                    || baseUrl.getHost() == null
                    || baseUrl.getRawUserInfo() != null
                    || baseUrl.getRawQuery() != null
                    || baseUrl.getRawFragment() != null) return false;
            return "https".equalsIgnoreCase(baseUrl.getScheme())
                    || ("http".equalsIgnoreCase(baseUrl.getScheme())
                            && LOOPBACK_HOSTS.contains(baseUrl.getHost().toLowerCase(Locale.ROOT)));
        }

        @AssertTrue(message = "Các timeout và khoảng chờ retry Telemetry phải lớn hơn 0")
        public boolean isTimingValid() {
            return isPositiveDuration(connectTimeout)
                    && isPositiveDuration(readTimeout)
                    && retryDelays != null
                    && retryDelays.stream().allMatch(RelaySettings::isPositiveDuration);
        }

        private static boolean isPositiveDuration(Duration duration) {
            return duration != null && duration.isPositive();
        }
    }
}
