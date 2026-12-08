package com.eduhub.curriculum.application.exception;

import com.eduhub.curriculum.api.dto.response.SubjectSimpleResponse;
import com.eduhub.shared.exception.BaseException;
import com.eduhub.shared.exception.ErrorCode;
import java.util.List;
import lombok.Getter;

@Getter
public class PrerequisiteCycleException extends BaseException {
    private final List<SubjectSimpleResponse> cycle;

    public PrerequisiteCycleException(List<SubjectSimpleResponse> cycle) {
        super(ErrorCode.PREREQUISITE_CYCLE);
        this.cycle = List.copyOf(cycle);
    }
}
