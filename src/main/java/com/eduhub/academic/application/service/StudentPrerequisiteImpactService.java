package com.eduhub.academic.application.service;

import com.eduhub.academic.api.dto.request.PrerequisiteImpactRequest;
import com.eduhub.academic.api.dto.response.PrerequisiteImpactResponse;
import com.eduhub.academic.api.dto.response.PrerequisiteImpactResponse.*;
import com.eduhub.academic.application.exception.StudentAcademicException;
import com.eduhub.academic.domain.enums.*;
import com.eduhub.academic.domain.enums.AcademicRequirementStatus;
import com.eduhub.academic.domain.enums.PrerequisiteAnalysisScope;
import com.eduhub.academic.domain.enums.PrerequisiteAnalysisStatus;
import com.eduhub.academic.domain.policy.PrerequisiteImpactPolicy;
import com.eduhub.curriculum.api.dto.response.StudentCurriculumResponse;
import com.eduhub.curriculum.application.facade.CurriculumFacade;
import com.eduhub.enrollment.api.dto.response.PassedSubjectSemesterResponse;
import com.eduhub.enrollment.api.dto.response.StudentLearningHistoryResponse;
import com.eduhub.enrollment.api.dto.response.StudentLearningHistoryResponse.LearningRecordResponse;
import com.eduhub.enrollment.application.facade.EnrollmentFacade;
import com.eduhub.identity.application.facade.IdentityFacade;
import com.eduhub.identity.domain.enums.AccessTokenPurpose;
import com.eduhub.identity.domain.enums.RoleName;
import com.eduhub.people.api.dto.response.StudentAcademicProfileResponse;
import com.eduhub.people.application.facade.PeopleFacade;
import com.eduhub.scheduling.api.dto.response.SemesterResponse;
import com.eduhub.scheduling.application.facade.SchedulingFacade;
import com.eduhub.shared.common.TextsNormalizer;
import com.eduhub.shared.exception.ErrorCode;
import java.time.*;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** Đọc CTĐT/lịch sử thật trong cùng snapshot, phân tích độc lập từng môn và không ghi học vụ. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class StudentPrerequisiteImpactService {
    private static final int MAXIMUM_GRAPH_SUBJECTS = 2000;
    private static final int GRAPH_QUERY_BATCH_SIZE = 500;
    private static final int MAXIMUM_DEPENDENT_PATHS = 200;
    private static final int MAXIMUM_CHAIN_LENGTH = 64;
    private final IdentityFacade identityFacade;
    private final PeopleFacade.Academic peopleFacade;
    private final EnrollmentFacade.StudentRecords studentRecords;
    private final CurriculumFacade.Academic curriculumFacade;
    private final SchedulingFacade.AcademicCalendar academicCalendar;
    private final Clock clock;

    public PrerequisiteImpactResponse analyzeMyPrerequisites(Jwt principal, PrerequisiteImpactRequest request) {
        var student = requireStudentForPrerequisiteAnalysis(principal);
        var history = studentRecords.findLearningHistory(student.studentId());
        var semester = academicCalendar.findCurrentSemester().orElse(null);
        var response = initializePrerequisiteResponse(request, history, semester);
        if (semester == null || semester.getStartDate() == null)
            return response.status(PrerequisiteAnalysisStatus.DATA_INCOMPLETE)
                    .message("Chưa có kỳ hiện tại khả dụng để phân tích tiên quyết.")
                    .build();

        var currentCourses = history.enrollments().stream()
                .filter(course -> semester.getId().equals(course.semesterId()))
                .sorted(Comparator.comparing(LearningRecordResponse::subjectCode)
                        .thenComparing(LearningRecordResponse::enrollmentId))
                .toList();
        var curriculum = curriculumFacade
                .findCurriculum(student.majorId(), student.cohortId(), student.trainingType())
                .orElse(null);
        var subjectsById = indexSubjectsById(curriculum, currentCourses);
        var selection = resolveSubjectSelection(request, currentCourses, subjectsById);
        if (selection.clarification() != null)
            return response.status(PrerequisiteAnalysisStatus.NEEDS_CLARIFICATION)
                    .pendingCourseReferences(request.courseReferences())
                    .message(selection.clarification())
                    .build();

        var passedHistory = loadPassedSubjectHistory(student.studentId(), semester, history.historyComplete());
        var graph = loadPrerequisiteGraph(subjectsById);
        boolean graphComplete = curriculum != null
                && graph.complete()
                && PrerequisiteImpactPolicy.isAcyclic(graph.prerequisitesBySubjectId());
        var impact = analyzeSelectedSubjects(
                selection.subjectIds(), currentCourses, subjectsById, graph, passedHistory, graphComplete);
        return buildImpactResponse(
                response,
                history.scopeNotice(),
                selection.subjectIds(),
                subjectsById,
                impact,
                passedHistory.complete(),
                graphComplete);
    }

    private StudentAcademicProfileResponse requireStudentForPrerequisiteAnalysis(Jwt principal) {
        if (principal == null) throw new StudentAcademicException(ErrorCode.UNAUTHENTICATED);
        if (!AccessTokenPurpose.ACCESS.name().equals(principal.getClaim(AccessTokenPurpose.CLAIM_NAME)))
            throw new StudentAcademicException(ErrorCode.FIRST_LOGIN_REQUIRED);
        var user = identityFacade.requireCurrentUser(principal);
        if (!RoleName.STUDENT.name().equals(user.getRole())) throw new StudentAcademicException(ErrorCode.UNAUTHORIZED);
        return peopleFacade.findStudentByUserId(user.getId());
    }

    private PrerequisiteImpactResponse.PrerequisiteImpactResponseBuilder initializePrerequisiteResponse(
            PrerequisiteImpactRequest request, StudentLearningHistoryResponse history, SemesterResponse semester) {
        return PrerequisiteImpactResponse.builder()
                .scope(request.scope())
                .semester(semester)
                .historyComplete(history.historyComplete())
                .graphComplete(false)
                .courseReferences(request.courseReferences())
                .pendingCourseReferences(List.of())
                .courses(List.of())
                .prerequisiteStatus(AcademicRequirementStatus.INSUFFICIENT_DATA)
                .impactStatus(AcademicRequirementStatus.INSUFFICIENT_DATA)
                .calculatedAt(LocalDateTime.now(clock))
                .scopeNotice(history.scopeNotice());
    }

    private Map<Long, SubjectReferenceResponse> indexSubjectsById(
            StudentCurriculumResponse curriculum, List<LearningRecordResponse> currentCourses) {
        Map<Long, SubjectReferenceResponse> subjectsById = new LinkedHashMap<>();
        if (curriculum != null)
            curriculum.semesters().forEach(plannedSemester -> plannedSemester
                    .subjects()
                    .forEach(subject -> subjectsById.put(
                            subject.subjectId(),
                            new SubjectReferenceResponse(
                                    subject.subjectId(), subject.subjectCode(), subject.subjectName()))));
        currentCourses.forEach(course -> subjectsById.put(
                course.subjectId(),
                new SubjectReferenceResponse(course.subjectId(), course.subjectCode(), course.subjectName())));
        return subjectsById;
    }

    private SubjectSelection resolveSubjectSelection(
            PrerequisiteImpactRequest request,
            List<LearningRecordResponse> currentCourses,
            Map<Long, SubjectReferenceResponse> subjectsById) {
        var selectedSubjectIds = new LinkedHashSet<Long>();
        if (request.scope() == PrerequisiteAnalysisScope.SEMESTER_OVERVIEW) {
            currentCourses.forEach(course -> selectedSubjectIds.add(course.subjectId()));
            return new SubjectSelection(selectedSubjectIds, null);
        }
        if (request.courseReferences().isEmpty())
            return new SubjectSelection(Set.of(), "Bạn muốn phân tích mã hoặc tên môn nào trong CTĐT/kỳ hiện tại?");
        for (String reference : request.courseReferences()) {
            var matches = findSubjectMatches(subjectsById.values(), reference);
            if (matches.size() != 1)
                return new SubjectSelection(
                        Set.of(),
                        matches.isEmpty()
                                ? "Chưa đối chiếu được môn '" + reference
                                        + "' với CTĐT/kỳ hiện tại. Hãy cung cấp mã môn."
                                : "Có nhiều môn khớp '" + reference + "': "
                                        + matches.stream()
                                                .limit(8)
                                                .map(subject -> subject.subjectCode() + " — " + subject.subjectName())
                                                .collect(Collectors.joining(", "))
                                        + ". Bạn muốn chọn môn nào?");
            selectedSubjectIds.add(matches.getFirst().subjectId());
        }
        return new SubjectSelection(selectedSubjectIds, null);
    }

    private List<SubjectReferenceResponse> findSubjectMatches(
            Collection<SubjectReferenceResponse> subjects, String reference) {
        String normalizedReference = TextsNormalizer.normalizeKey(reference);
        var matches = subjects.stream()
                .filter(subject -> normalizedReference.equals(TextsNormalizer.normalizeKey(subject.subjectCode()))
                        || normalizedReference.equals(TextsNormalizer.normalizeKey(subject.subjectName())))
                .toList();
        if (matches.isEmpty())
            matches = subjects.stream()
                    .filter(subject ->
                            TextsNormalizer.normalizeKey(subject.subjectName()).contains(normalizedReference))
                    .toList();
        return matches;
    }

    private PassedSubjectHistory loadPassedSubjectHistory(
            Long studentId, SemesterResponse semester, boolean historyComplete) {
        // Giữ kỳ của cả kết quả đạt đã ẩn để không lấy kết quả cuối kỳ/tương lai mở tiên quyết đầu cùng kỳ.
        var passedSubjectSemesters = studentRecords.findPassedSubjectSemesters(studentId);
        var semesterIds = passedSubjectSemesters.stream()
                .map(PassedSubjectSemesterResponse::semesterId)
                .collect(Collectors.toSet());
        var semestersById = academicCalendar.findSemestersByIds(semesterIds).stream()
                .collect(Collectors.toMap(SemesterResponse::getId, Function.identity()));
        semestersById.put(semester.getId(), semester);
        Set<Long> passedBeforeSemester = new HashSet<>();
        Set<Long> passedThroughSemester = new HashSet<>();
        for (var passed : passedSubjectSemesters) {
            var passedSemester = semestersById.get(passed.semesterId());
            if (passedSemester == null || passedSemester.getStartDate() == null) {
                historyComplete = false;
                continue;
            }
            if (passedSemester.getStartDate().isBefore(semester.getStartDate()))
                passedBeforeSemester.add(passed.subjectId());
            if (!passedSemester.getStartDate().isAfter(semester.getStartDate()))
                passedThroughSemester.add(passed.subjectId());
        }
        return new PassedSubjectHistory(passedBeforeSemester, passedThroughSemester, historyComplete);
    }

    private SubjectImpactAnalysis analyzeSelectedSubjects(
            Set<Long> selectedSubjectIds,
            List<LearningRecordResponse> currentCourses,
            Map<Long, SubjectReferenceResponse> subjectsById,
            GraphSnapshot graph,
            PassedSubjectHistory passedHistory,
            boolean graphComplete) {
        var coursesBySubjectId =
                currentCourses.stream().collect(Collectors.groupingBy(LearningRecordResponse::subjectId));
        var analyses = new ArrayList<CourseImpactResponse>();
        boolean limited = graph.limited();
        for (var subjectId : selectedSubjectIds) {
            checkInterrupted();
            var analysis = PrerequisiteImpactPolicy.analyze(
                    subjectId,
                    graph.prerequisitesBySubjectId(),
                    passedHistory.passedBeforeSemester(),
                    passedHistory.passedThroughSemester(),
                    passedHistory.complete(),
                    graphComplete,
                    MAXIMUM_DEPENDENT_PATHS,
                    MAXIMUM_CHAIN_LENGTH);
            limited |= analysis.limited();
            analyses.add(toCourseImpact(
                    subjectId,
                    coursesBySubjectId.getOrDefault(subjectId, List.of()),
                    subjectsById,
                    passedHistory.passedThroughSemester(),
                    analysis));
        }
        return new SubjectImpactAnalysis(List.copyOf(analyses), limited);
    }

    private CourseImpactResponse toCourseImpact(
            Long subjectId,
            List<LearningRecordResponse> currentAttempts,
            Map<Long, SubjectReferenceResponse> subjectsById,
            Set<Long> passedThroughSemester,
            PrerequisiteImpactPolicy.Analysis analysis) {
        var currentAttempt = currentAttempts.isEmpty() ? null : currentAttempts.getFirst();
        var paths = analysis.affectedPaths().stream()
                .map(path -> new DependencyImpactResponse(
                        subjectReference(subjectsById, path.subjectIds().getLast()),
                        path.subjectIds().stream()
                                .map(pathId -> subjectReference(subjectsById, pathId))
                                .toList(),
                        path.status()))
                .toList();
        return new CourseImpactResponse(
                currentAttempt == null ? null : currentAttempt.enrollmentId(),
                subjectReference(subjectsById, subjectId),
                currentAttempt != null,
                currentAttempts.stream().anyMatch(course -> course.courseScore4() != null),
                passedThroughSemester.contains(subjectId),
                analysis.prerequisiteStatus(),
                analysis.prerequisites().stream()
                        .map(requirement -> new PrerequisiteResponse(
                                subjectReference(subjectsById, requirement.subjectId()),
                                requirement.passedBeforeSemester()))
                        .toList(),
                analysis.failureAssumptionApplicable(),
                analysis.impactStatus(),
                paths.stream().filter(path -> path.path().size() == 2).toList(),
                paths.stream().filter(path -> path.path().size() > 2).toList());
    }

    private PrerequisiteImpactResponse buildImpactResponse(
            PrerequisiteImpactResponse.PrerequisiteImpactResponseBuilder response,
            String historyNotice,
            Set<Long> selectedSubjectIds,
            Map<Long, SubjectReferenceResponse> subjectsById,
            SubjectImpactAnalysis impact,
            boolean historyComplete,
            boolean graphComplete) {
        var analyses = impact.courses();
        String notice = Objects.requireNonNullElse(historyNotice, "");
        if (!graphComplete) notice += " Chưa đủ CTĐT/đồ thị tiên quyết nhất quán để kết luận đầy đủ.";
        if (!historyComplete) notice += " Chưa đủ lịch sử theo mốc kỳ để xác nhận các môn chưa đạt.";
        return response.historyComplete(historyComplete)
                .graphComplete(graphComplete)
                .status(
                        impact.limited()
                                ? PrerequisiteAnalysisStatus.SEARCH_LIMIT_REACHED
                                : !graphComplete || !historyComplete
                                        ? PrerequisiteAnalysisStatus.DATA_INCOMPLETE
                                        : PrerequisiteAnalysisStatus.COMPLETED)
                .courses(analyses)
                .courseReferences(selectedSubjectIds.stream()
                        .map(subjectId ->
                                subjectReference(subjectsById, subjectId).subjectCode())
                        .toList())
                .prerequisiteStatus(combineStatuses(analyses.stream()
                        .map(CourseImpactResponse::prerequisiteStatus)
                        .toList()))
                .impactStatus(combineStatuses(analyses.stream()
                        .map(CourseImpactResponse::impactStatus)
                        .toList()))
                .scopeNotice(notice)
                .calculatedAt(LocalDateTime.now(clock))
                .message(
                        analyses.isEmpty()
                                ? "Kỳ hiện tại chưa có học phần đăng ký để phân tích."
                                : "Mỗi môn được xét độc lập khi không đạt; không gán F đồng thời cho toàn kỳ. "
                                        + "Ảnh hưởng theo quan hệ hiện hành, chưa đủ căn cứ kết luận lùi kỳ hoặc ngày tốt nghiệp.")
                .build();
    }

    private GraphSnapshot loadPrerequisiteGraph(Map<Long, SubjectReferenceResponse> subjectsById) {
        var prerequisitesBySubjectId = new LinkedHashMap<Long, List<Long>>();
        var pendingSubjectIds = new ArrayDeque<>(subjectsById.keySet());
        var scheduledSubjectIds = new HashSet<>(subjectsById.keySet());
        boolean complete = subjectsById.size() <= MAXIMUM_GRAPH_SUBJECTS;
        boolean limited = !complete;
        while (!pendingSubjectIds.isEmpty() && prerequisitesBySubjectId.size() < MAXIMUM_GRAPH_SUBJECTS) {
            checkInterrupted();
            var batch = takeNextPrerequisiteBatch(
                    pendingSubjectIds, MAXIMUM_GRAPH_SUBJECTS - prerequisitesBySubjectId.size());
            var responses = curriculumFacade.findPrerequisitesBySubjectIds(batch);
            var returnedIds = new HashSet<Long>();
            for (var subject : responses) {
                if (!batch.contains(subject.subjectId()) || subject.prerequisites() == null) {
                    complete = false;
                    continue;
                }
                returnedIds.add(subject.subjectId());
                var prerequisiteIds = new ArrayList<Long>();
                for (var prerequisite : subject.prerequisites()) {
                    if (prerequisite == null || prerequisite.getId() == null) {
                        complete = false;
                        continue;
                    }
                    prerequisiteIds.add(prerequisite.getId());
                    if (!scheduledSubjectIds.contains(prerequisite.getId())) {
                        if (scheduledSubjectIds.size() >= MAXIMUM_GRAPH_SUBJECTS) {
                            complete = false;
                            limited = true;
                            continue;
                        }
                        scheduledSubjectIds.add(prerequisite.getId());
                        pendingSubjectIds.add(prerequisite.getId());
                        subjectsById.put(
                                prerequisite.getId(),
                                new SubjectReferenceResponse(
                                        prerequisite.getId(),
                                        prerequisite.getSubjectCode(),
                                        prerequisite.getSubjectName()));
                    }
                }
                prerequisitesBySubjectId.put(subject.subjectId(), List.copyOf(prerequisiteIds));
            }
            if (!returnedIds.containsAll(batch)) complete = false;
        }
        if (!pendingSubjectIds.isEmpty()) {
            complete = false;
            limited = true;
        }
        return new GraphSnapshot(prerequisitesBySubjectId, complete, limited);
    }

    private Set<Long> takeNextPrerequisiteBatch(Deque<Long> pendingSubjectIds, int remainingGraphCapacity) {
        var batch = new LinkedHashSet<Long>();
        while (!pendingSubjectIds.isEmpty()
                && batch.size() < GRAPH_QUERY_BATCH_SIZE
                && batch.size() < remainingGraphCapacity) batch.add(pendingSubjectIds.removeFirst());
        return batch;
    }

    private SubjectReferenceResponse subjectReference(
            Map<Long, SubjectReferenceResponse> subjectsById, Long subjectId) {
        return subjectsById.getOrDefault(
                subjectId, new SubjectReferenceResponse(subjectId, null, "Chưa đủ thông tin học phần"));
    }

    private AcademicRequirementStatus combineStatuses(List<AcademicRequirementStatus> statuses) {
        if (statuses.contains(AcademicRequirementStatus.BLOCKED)) return AcademicRequirementStatus.BLOCKED;
        if (statuses.isEmpty() || statuses.contains(AcademicRequirementStatus.INSUFFICIENT_DATA))
            return AcademicRequirementStatus.INSUFFICIENT_DATA;
        return AcademicRequirementStatus.SATISFIED;
    }

    private void checkInterrupted() {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException();
    }

    private record GraphSnapshot(Map<Long, List<Long>> prerequisitesBySubjectId, boolean complete, boolean limited) {}

    private record SubjectSelection(Set<Long> subjectIds, String clarification) {}

    private record PassedSubjectHistory(
            Set<Long> passedBeforeSemester, Set<Long> passedThroughSemester, boolean complete) {}

    private record SubjectImpactAnalysis(List<CourseImpactResponse> courses, boolean limited) {}
}
