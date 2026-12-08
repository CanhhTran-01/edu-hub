package com.eduhub.curriculum.application.exception;

import com.eduhub.curriculum.api.dto.response.SubjectSimpleResponse;
import com.eduhub.shared.exception.BaseException;
import com.eduhub.shared.exception.ErrorCode;
import java.util.List;
import lombok.Getter;

@Getter
public class SubjectHasDependentsException extends BaseException {
    private final List<SubjectSimpleResponse> dependentSubjects;

    public SubjectHasDependentsException(List<SubjectSimpleResponse> dependentSubjects) {
        super(ErrorCode.SUBJECT_IN_USE);
        this.dependentSubjects = List.copyOf(dependentSubjects);
    }
}
