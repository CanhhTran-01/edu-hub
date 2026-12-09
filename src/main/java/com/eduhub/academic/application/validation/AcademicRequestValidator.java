package com.eduhub.academic.application.validation;

import com.eduhub.academic.api.dto.request.GpaGoalRequest;
import com.eduhub.academic.api.dto.request.GpaSimulationRequest;
import com.eduhub.academic.api.dto.request.GraduationGoalRequest;
import com.eduhub.academic.api.dto.request.PrerequisiteImpactRequest;
import com.eduhub.academic.application.exception.GpaSimulationException;
import com.eduhub.academic.application.exception.StudentAcademicException;
import com.eduhub.shared.exception.ErrorCode;
import jakarta.validation.Path;
import jakarta.validation.Validator;
import java.util.stream.StreamSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Kiểm tra DTO được truyền trực tiếp qua facade hoặc do solver tạo trong Java. */
@Component
@RequiredArgsConstructor
public class AcademicRequestValidator {
    private final Validator validator;

    public void validateSimulationRequest(GpaSimulationRequest request) {
        if (request == null)
            throw new GpaSimulationException(ErrorCode.VALIDATION_ERROR, "request", "Phải gửi dữ liệu mô phỏng.");

        validator.validate(request).stream().findFirst().ifPresent(violation -> {
            throw new GpaSimulationException(
                    ErrorCode.VALIDATION_ERROR, violation.getPropertyPath().toString(), violation.getMessage());
        });
    }

    public void validateGpaGoalRequest(GpaGoalRequest request) {
        if (request == null)
            throw new GpaSimulationException(
                    ErrorCode.VALIDATION_ERROR, "conditions", "Danh sách điều kiện GPA không hợp lệ.");

        var violations = validator.validate(request);
        if (violations.isEmpty()) return;

        boolean invalidConditionList = violations.stream().anyMatch(violation -> StreamSupport.stream(
                        violation.getPropertyPath().spliterator(), false)
                .noneMatch(Path.Node::isInIterable));
        throw new GpaSimulationException(
                ErrorCode.VALIDATION_ERROR,
                "conditions",
                invalidConditionList
                        ? "Danh sách điều kiện GPA không hợp lệ."
                        : "Mỗi điều kiện phải có môn, cách so sánh và mức điểm phù hợp.");
    }

    public void validateGraduationGoalRequest(GraduationGoalRequest request) {
        requireValidAcademicRequest(request);
    }

    public void validatePrerequisiteImpactRequest(PrerequisiteImpactRequest request) {
        requireValidAcademicRequest(request);
    }

    private void requireValidAcademicRequest(Object request) {
        if (request == null || !validator.validate(request).isEmpty())
            throw new StudentAcademicException(ErrorCode.VALIDATION_ERROR);
    }
}
