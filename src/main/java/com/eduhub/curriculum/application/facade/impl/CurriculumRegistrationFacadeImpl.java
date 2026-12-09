package com.eduhub.curriculum.application.facade.impl;

import com.eduhub.curriculum.api.dto.response.SubjectResponse;
import com.eduhub.curriculum.api.dto.response.SubjectSimpleResponse;
import com.eduhub.curriculum.application.exception.SubjectException;
import com.eduhub.curriculum.application.facade.CurriculumFacade;
import com.eduhub.curriculum.domain.enums.SubjectStatus;
import com.eduhub.curriculum.domain.model.Subject;
import com.eduhub.curriculum.domain.model.SubjectPrerequisite;
import com.eduhub.curriculum.domain.repository.SubjectPrerequisiteRepository;
import com.eduhub.curriculum.domain.repository.SubjectRepository;
import com.eduhub.shared.exception.ErrorCode;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CurriculumRegistrationFacadeImpl implements CurriculumFacade.Registration {
    private final SubjectRepository subjectRepository;
    private final SubjectPrerequisiteRepository prerequisiteRepository;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<SubjectResponse> requireRegistrationSubjects(Set<Long> subjectIds) {
        if (subjectIds.isEmpty()) return List.of();

        List<Subject> subjects = lockActiveRegistrationSubjects(subjectIds);
        var prerequisitesBySubjectId = prerequisiteRepository.findAllBySubject_IdInAndDeletedFalse(subjectIds).stream()
                .collect(Collectors.groupingBy(link -> link.getSubject().getId()));

        return subjects.stream()
                .map(subject -> toRegistrationSubjectResponse(
                        subject, prerequisitesBySubjectId.getOrDefault(subject.getId(), List.of())))
                .toList();
    }

    private List<Subject> lockActiveRegistrationSubjects(Set<Long> subjectIds) {
        // Khóa đọc môn gốc đồng bộ với PUT tín chỉ và thay tiên quyết, giữ đến cuối transaction đăng ký.
        List<Subject> subjects = subjectRepository.findAllByIdInAndDeletedFalseOrderByIdAsc(subjectIds);
        if (subjects.size() != subjectIds.size()) throw new SubjectException(ErrorCode.SUBJECT_NOT_FOUND);
        if (subjects.stream().anyMatch(subject -> subject.getStatus() != SubjectStatus.ACTIVE))
            throw new SubjectException(ErrorCode.SUBJECT_NOT_ACTIVE);
        return subjects;
    }

    private SubjectResponse toRegistrationSubjectResponse(
            Subject subject, List<SubjectPrerequisite> prerequisiteLinks) {
        // Tiên quyết đã ngừng mở vẫn là yêu cầu học tập; không bỏ điều kiện vì trạng thái danh mục.
        List<SubjectSimpleResponse> prerequisites = prerequisiteLinks.stream()
                .map(SubjectPrerequisite::getPrerequisiteSubject)
                .map(this::toRegistrationPrerequisiteResponse)
                .toList();
        return SubjectResponse.builder()
                .id(subject.getId())
                .subjectCode(subject.getSubjectCode())
                .subjectName(subject.getSubjectName())
                .credits(subject.getCredits())
                .totalTeachingPeriods(subject.getTotalTeachingPeriods())
                .status(subject.getStatus())
                .description(subject.getDescription())
                .prerequisites(prerequisites)
                .requiredBy(List.of())
                .build();
    }

    private SubjectSimpleResponse toRegistrationPrerequisiteResponse(Subject prerequisite) {
        return SubjectSimpleResponse.builder()
                .id(prerequisite.getId())
                .subjectCode(prerequisite.getSubjectCode())
                .subjectName(prerequisite.getSubjectName())
                .credits(prerequisite.getCredits())
                .build();
    }
}
