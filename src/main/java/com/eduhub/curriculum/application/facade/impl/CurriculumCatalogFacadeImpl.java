package com.eduhub.curriculum.application.facade.impl;

import com.eduhub.curriculum.api.dto.response.CurriculumResponse;
import com.eduhub.curriculum.api.dto.response.CurriculumSubjectResponse;
import com.eduhub.curriculum.application.facade.CurriculumFacade;
import com.eduhub.curriculum.domain.enums.TrainingType;
import com.eduhub.curriculum.domain.model.Curriculum;
import com.eduhub.curriculum.domain.repository.CurriculumRepository;
import com.eduhub.curriculum.domain.repository.CurriculumSubjectRepository;
import com.eduhub.people.application.facade.PeopleFacade;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CurriculumCatalogFacadeImpl implements CurriculumFacade.Catalog {
    private final CurriculumRepository curriculumRepository;
    private final CurriculumSubjectRepository curriculumSubjectRepository;
    private final PeopleFacade.Cohorts peopleCohorts;

    @Override
    public Optional<CurriculumResponse> findById(Long curriculumId) {
        return curriculumRepository.findByIdAndDeletedFalse(curriculumId).map(this::loadCurriculumResponse);
    }

    @Override
    public Optional<CurriculumResponse> findCurriculum(Long majorId, Long cohortId, TrainingType trainingType) {
        return curriculumRepository
                .findByMajor_IdAndCohortIdAndTrainingTypeAndDeletedFalse(majorId, cohortId, trainingType)
                .map(this::loadCurriculumResponse);
    }

    private CurriculumResponse loadCurriculumResponse(Curriculum curriculum) {
        List<CurriculumSubjectResponse> subjects = findCurriculumSubjects(curriculum.getId());
        Long cohortId = curriculum.getCohortId();
        String cohortCode = findCohortCode(cohortId);
        return CurriculumResponse.builder()
                .id(curriculum.getId())
                .curriculumCode(curriculum.getCurriculumCode())
                .curriculumName(curriculum.getCurriculumName())
                .majorId(curriculum.getMajor().getId())
                .majorName(curriculum.getMajor().getMajorName())
                .cohortId(cohortId)
                .cohortCode(cohortCode)
                .trainingType(curriculum.getTrainingType().name())
                .durationSemesters(curriculum.getDurationSemesters())
                .totalCredits(subjects.stream()
                        .mapToInt(CurriculumSubjectResponse::getCredits)
                        .sum())
                .requiredGraduationCredits(curriculum.getRequiredGraduationCredits())
                .subjects(subjects)
                .build();
    }

    private List<CurriculumSubjectResponse> findCurriculumSubjects(Long curriculumId) {
        return curriculumSubjectRepository
                .findAllByCurriculum_IdAndDeletedFalseOrderByRecommendSemesterAscIdAsc(curriculumId)
                .stream()
                .filter(link -> !link.getSubject().isDeleted())
                .map(link -> CurriculumSubjectResponse.builder()
                        .subjectId(link.getSubject().getId())
                        .subjectCode(link.getSubject().getSubjectCode())
                        .subjectName(link.getSubject().getSubjectName())
                        .credits(link.getSubject().getCredits())
                        .recommendSemester(link.getRecommendSemester())
                        .subjectType(link.getSubjectType())
                        .build())
                .toList();
    }

    private String findCohortCode(Long cohortId) {
        // ID lịch sử được giữ kể cả khóa đã xóa; mã hiển thị chỉ lấy từ khóa chưa xóa qua People.
        if (cohortId == null) {
            return null;
        }
        return peopleCohorts.findCohortsByIds(Set.of(cohortId)).stream()
                .findFirst()
                .map(cohort -> cohort.cohortCode())
                .orElse(null);
    }
}
