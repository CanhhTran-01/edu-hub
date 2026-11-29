package com.eduhub.edu_hub.enrollment.infrastructure.config;

import static org.assertj.core.api.Assertions.*;

import com.eduhub.edu_hub.enrollment.domain.policy.CourseGradePolicy;
import com.eduhub.edu_hub.enrollment.domain.policy.CourseGradePolicy.GradeBand;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;

class CourseGradeSettingsTest {
    @Test
    void applicationYamlSeparatesAFromAPlusWithoutStartingASpringContext() throws IOException {
        var propertySources =
                new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yaml"));
        var gradeScale = new Binder(ConfigurationPropertySources.from(propertySources))
                .bind("enrollment.grading.grade-scale", Bindable.listOf(GradeBand.class))
                .get();
        var gradeA = CourseGradePolicy.calculateGrade(new BigDecimal("8.5"), new BigDecimal("8.5"), gradeScale);
        var gradeAPlus = CourseGradePolicy.calculateGrade(new BigDecimal("9"), new BigDecimal("9"), gradeScale);
        assertThat(gradeA.letter()).isEqualTo("A");
        assertThat(gradeA.score4()).isEqualByComparingTo("3.8");
        assertThat(gradeAPlus.letter()).isEqualTo("A+");
        assertThat(gradeAPlus.score4()).isEqualByComparingTo("4");
    }

    @Test
    void bindsExplicitGradeBandsWithoutStartingASpringContext() {
        var configuration = new MapConfigurationPropertySource(Map.of(
                "enrollment.grading.grade-scale[0].minimum-score", "0",
                "enrollment.grading.grade-scale[0].letter", "F",
                "enrollment.grading.grade-scale[0].grade-point", "0",
                "enrollment.grading.grade-scale[1].minimum-score", "4",
                "enrollment.grading.grade-scale[1].letter", "D",
                "enrollment.grading.grade-scale[1].grade-point", "1"));
        var settings = new Binder(configuration)
                .bind("enrollment.grading", Bindable.of(CourseGradeSettings.class))
                .get();
        var bands = CourseGradePolicy.requireValidScale(settings.getGradeScale());
        assertThat(bands).hasSize(2);
        assertThat(bands.getLast().minimumScore()).isEqualByComparingTo("4");
        assertThat(new CourseGradeSettings().getGradeScale()).isEmpty();
        assertThat(new CourseGradeSettings().getGradeCorrectionWindow()).isEqualTo(Duration.ofDays(14));
    }

    @ParameterizedTest
    @CsvSource({"30d,PT720H", "12h,PT12H", "45m,PT45M", "0,PT0S", "3,PT72H"})
    void bindsTheConfiguredWindowWithExplicitUnitsOrDaysByDefault(String configuredWindow, String expectedWindow) {
        var configuration = new MapConfigurationPropertySource(
                Map.of("enrollment.grading.grade-correction-window", configuredWindow));
        var settings = new Binder(configuration)
                .bind("enrollment.grading", Bindable.of(CourseGradeSettings.class))
                .get();
        assertThat(settings.getGradeCorrectionWindow()).isEqualTo(Duration.parse(expectedWindow));
    }
}
