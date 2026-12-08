package com.eduhub.curriculum.application.facade.impl;

import com.eduhub.curriculum.api.dto.response.StudentCurriculumResponse;
import com.eduhub.curriculum.api.dto.response.SubjectPrerequisitesResponse;
import com.eduhub.curriculum.api.dto.response.*;
import com.eduhub.curriculum.application.facade.CurriculumFacade;
import com.eduhub.curriculum.application.service.StudentCurriculumQueryService;
import com.eduhub.curriculum.domain.enums.TrainingType;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CurriculumAcademicFacadeImpl implements CurriculumFacade.Academic {
    private final StudentCurriculumQueryService studentCurriculumQueryService;

    @Override
    public Optional<StudentCurriculumResponse> findCurriculum(Long majorId, Long cohortId, TrainingType trainingType) {
        return studentCurriculumQueryService.findCurriculum(majorId, cohortId, trainingType);
    }

    @Override
    public List<SubjectPrerequisitesResponse> findPrerequisitesBySubjectIds(Set<Long> subjectIds) {
        return studentCurriculumQueryService.findPrerequisitesBySubjectIds(subjectIds);
    }
}
