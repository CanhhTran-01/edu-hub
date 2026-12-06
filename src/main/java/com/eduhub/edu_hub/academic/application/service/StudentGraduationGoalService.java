package com.eduhub.edu_hub.academic.application.service;

import com.eduhub.edu_hub.academic.api.dto.request.GraduationGoalRequest;
import com.eduhub.edu_hub.academic.api.dto.response.GraduationGoalResponse;
import com.eduhub.edu_hub.academic.api.dto.response.GraduationGoalResponse.*;
import com.eduhub.edu_hub.academic.application.exception.StudentAcademicException;
import com.eduhub.edu_hub.academic.domain.enums.GraduationGoalStatus;
import com.eduhub.edu_hub.academic.domain.policy.AcademicPerformancePolicy;
import com.eduhub.edu_hub.academic.domain.policy.AcademicPerformancePolicy.GradedAttempt;
import com.eduhub.edu_hub.academic.domain.policy.GraduationGoalPolicy;
import com.eduhub.edu_hub.curriculum.api.dto.response.StudentCurriculumResponse.PlannedSubjectResponse;
import com.eduhub.edu_hub.curriculum.application.facade.CurriculumFacade;
import com.eduhub.edu_hub.curriculum.domain.enums.SubjectType;
import com.eduhub.edu_hub.enrollment.api.dto.response.CourseGradeScaleResponse;
import com.eduhub.edu_hub.enrollment.api.dto.response.PassedSubjectSemesterResponse;
import com.eduhub.edu_hub.enrollment.api.dto.response.StudentLearningHistoryResponse.LearningRecordResponse;
import com.eduhub.edu_hub.enrollment.application.facade.EnrollmentFacade;
import com.eduhub.edu_hub.enrollment.domain.enums.EnrollmentStatus;
import com.eduhub.edu_hub.identity.application.facade.IdentityFacade;
import com.eduhub.edu_hub.identity.domain.enums.AccessTokenPurpose;
import com.eduhub.edu_hub.identity.domain.enums.RoleName;
import com.eduhub.edu_hub.people.application.facade.PeopleFacade;
import com.eduhub.edu_hub.scheduling.api.dto.response.SemesterResponse;
import com.eduhub.edu_hub.scheduling.application.facade.SchedulingFacade;
import com.eduhub.edu_hub.shared.common.TextsNormalizer;
import com.eduhub.edu_hub.shared.exception.ErrorCode;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** Đọc kế hoạch qua facade trong snapshot ngắn; chỉ phân tích, không ghi điểm, mục tiêu hoặc đăng ký. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class StudentGraduationGoalService {
    private static final int MAXIMUM_CURRICULUM_SUBJECTS = 2000;
    // TODO(GRADUATION_REQUIREMENTS): Bổ sung xét nhóm tự chọn, chứng chỉ và tương đương sau khi có quy chế/dữ liệu
    //  chính thức. Hiện chỉ kết luận GPA trên kế hoạch đã xác định, không thay việc xét đủ điều kiện tốt nghiệp.
    private static final String ANALYSIS_SCOPE = "Chỉ xét GPA trên kế hoạch này theo dữ liệu hiện hành; "
            + "không xác nhận nhóm tự chọn, chứng chỉ, công nhận tương đương hoặc thời điểm tốt nghiệp. "
            + "Mốc trung bình là cận toán học; từng môn vẫn phải đạt mức điểm hợp lệ và hoàn thành tiên quyết.";
    private final IdentityFacade identityFacade;
    private final PeopleFacade.Academic peopleFacade;
    private final EnrollmentFacade.StudentRecords studentRecords;
    private final EnrollmentFacade.GradeScale gradeScaleFacade;
    private final CurriculumFacade.Academic curriculumFacade;
    private final SchedulingFacade.AcademicCalendar academicCalendar;
    private final Clock clock;

    public GraduationGoalResponse analyzeMyGraduationGoal(Jwt principal, GraduationGoalRequest request) {
        if (principal == null) throw new StudentAcademicException(ErrorCode.UNAUTHENTICATED);
        if (!AccessTokenPurpose.ACCESS.name().equals(principal.getClaim(AccessTokenPurpose.CLAIM_NAME)))
            throw new StudentAcademicException(ErrorCode.FIRST_LOGIN_REQUIRED);
        var user = identityFacade.requireCurrentUser(principal);
        if (!RoleName.STUDENT.name().equals(user.getRole())) throw new StudentAcademicException(ErrorCode.UNAUTHORIZED);
        validateRequest(request);
        var student = peopleFacade.findStudentByUserId(user.getId());
        var history = studentRecords.findLearningHistory(student.studentId());
        var curriculum = curriculumFacade
                .findCurriculum(student.majorId(), student.cohortId(), student.trainingType())
                .orElse(null);
        var response = GraduationGoalResponse.builder()
                .status(GraduationGoalStatus.DATA_INCOMPLETE)
                .curriculumId(curriculum == null ? null : curriculum.curriculumId())
                .historyComplete(history.historyComplete())
                .targetGpa(student.targetGpa())
                .requiredGraduationCredits(curriculum == null ? null : curriculum.requiredGraduationCredits())
                .electiveCourseReferences(List.of())
                .electiveSelectionConfirmed(false)
                .pendingElectiveCourseReferences(request.electiveCourseReferences())
                .availableElectiveCourses(List.of())
                .remainingCourses(List.of())
                .scopeNotice(Objects.requireNonNullElse(history.scopeNotice(), "") + " " + ANALYSIS_SCOPE)
                .calculatedAt(LocalDateTime.now(clock));
        if (!history.historyComplete() || curriculum == null)
            return response.message("Chưa đủ lịch sử toàn khóa hoặc CTĐT để phân tích mục tiêu tốt nghiệp.")
                    .build();

        var passedSubjectSemesters = studentRecords.findPassedSubjectSemesters(student.studentId());
        var semesterIds = history.enrollments().stream()
                .map(LearningRecordResponse::semesterId)
                .collect(Collectors.toSet());
        passedSubjectSemesters.forEach(passed -> semesterIds.add(passed.semesterId()));
        var semestersById = academicCalendar.findSemestersByIds(semesterIds).stream()
                .collect(Collectors.toMap(SemesterResponse::getId, Function.identity()));
        if (!semestersById.keySet().containsAll(semesterIds)
                || semestersById.values().stream().anyMatch(semester -> semester.getStartDate() == null))
            return response.message("Thiếu mốc kỳ của lịch sử học tập; chưa thể chọn đúng lượt tính GPA.")
                    .build();
        LocalDate today = LocalDate.now(clock);
        var observedCourses = history.enrollments().stream()
                .filter(course ->
                        !semestersById.get(course.semesterId()).getStartDate().isAfter(today))
                .toList();
        var passedThroughToday = passedSubjectSemesters.stream()
                .filter(passed ->
                        !semestersById.get(passed.semesterId()).getStartDate().isAfter(today))
                .map(PassedSubjectSemesterResponse::subjectId)
                .collect(Collectors.toSet());
        observedCourses.stream()
                .filter(course -> course.status() == EnrollmentStatus.COMPLETED)
                .map(LearningRecordResponse::subjectId)
                .forEach(passedThroughToday::add);
        var gradedAttempts = observedCourses.stream()
                .filter(course ->
                        course.status() == EnrollmentStatus.COMPLETED || course.status() == EnrollmentStatus.FAILED)
                .filter(course -> course.courseScore4() != null)
                .map(course -> new GradedAttempt(
                        course.enrollmentId(),
                        course.subjectId(),
                        course.credits(),
                        course.academicYearStart(),
                        course.semesterNumber(),
                        course.registeredAt(),
                        course.courseScore4(),
                        course.status() == EnrollmentStatus.COMPLETED))
                .toList();
        var latestGrades = AcademicPerformancePolicy.selectLatestAttemptsBySubject(gradedAttempts);
        response.cumulativeGpa(AcademicPerformancePolicy.calculateGpa(latestGrades))
                .currentGradedCredits(AcademicPerformancePolicy.calculateGradedCredits(latestGrades));

        var subjects = curriculum.semesters().stream()
                .flatMap(semester -> semester.subjects().stream())
                .toList();
        if (subjects.size() > MAXIMUM_CURRICULUM_SUBJECTS
                || curriculum.requiredGraduationCredits() <= 0
                || subjects.stream()
                        .anyMatch(subject ->
                                subject.subjectId() == null || subject.credits() <= 0 || subject.subjectType() == null)
                || subjects.stream()
                                .map(PlannedSubjectResponse::subjectId)
                                .distinct()
                                .count()
                        != subjects.size())
            return response.message("CTĐT thiếu, trùng học phần hoặc vượt phạm vi phân tích khả dụng.")
                    .build();
        var electives = subjects.stream()
                .filter(subject -> subject.subjectType() == SubjectType.ELECTIVE)
                .sorted(Comparator.comparing(PlannedSubjectResponse::subjectCode))
                .toList();
        response.availableElectiveCourses(electives.stream()
                .map(subject -> new ElectiveCourseResponse(
                        subject.subjectId(), subject.subjectCode(), subject.subjectName(), subject.credits()))
                .toList());
        if (request.expectedCurriculumId() != null
                && !request.expectedCurriculumId().equals(curriculum.curriculumId()))
            return response.status(GraduationGoalStatus.NEEDS_CLARIFICATION)
                    .message(
                            "CTĐT đã thay đổi từ lần phân tích trước. Hãy xác nhận lại kế hoạch tự chọn cho CTĐT hiện tại.")
                    .build();

        var selectedElectiveIds = new LinkedHashSet<Long>();
        for (String reference : request.electiveCourseReferences()) {
            checkInterrupted();
            String normalizedReference = TextsNormalizer.normalizeKey(reference);
            var matches = electives.stream()
                    .filter(subject -> normalizedReference.equals(TextsNormalizer.normalizeKey(subject.subjectCode()))
                            || normalizedReference.equals(TextsNormalizer.normalizeKey(subject.subjectName())))
                    .toList();
            if (matches.isEmpty())
                matches = electives.stream()
                        .filter(subject -> TextsNormalizer.normalizeKey(subject.subjectName())
                                .contains(normalizedReference))
                        .toList();
            if (matches.size() != 1)
                return response.status(GraduationGoalStatus.NEEDS_CLARIFICATION)
                        .message("Chưa xác định duy nhất môn tự chọn '" + reference
                                + "'. Hãy dùng mã trong danh sách tự chọn.")
                        .build();
            selectedElectiveIds.add(matches.getFirst().subjectId());
        }
        response.electiveCourseReferences(electives.stream()
                        .filter(subject -> selectedElectiveIds.contains(subject.subjectId()))
                        .map(PlannedSubjectResponse::subjectCode)
                        .toList())
                .pendingElectiveCourseReferences(List.of())
                .electiveSelectionConfirmed(request.electiveSelectionConfirmed());
        if (!electives.isEmpty() && !request.electiveSelectionConfirmed())
            return response.status(GraduationGoalStatus.NEEDS_CLARIFICATION)
                    .message(
                            "CTĐT có học phần tự chọn. Hãy nêu toàn bộ môn tự chọn dự định học và xác nhận tập này; "
                                    + "có thể xác nhận không chọn thêm môn nào. Backend không mặc định phải học toàn bộ danh mục.")
                    .build();

        var latestBySubject =
                latestGrades.stream().collect(Collectors.toMap(GradedAttempt::subjectId, Function.identity()));
        // Lượt đã đăng ký cho kỳ sắp tới là một phần kế hoạch thật, dù kết quả kỳ tương lai vẫn bị loại khỏi GPA nền.
        var pendingBySubject = history.enrollments().stream()
                .filter(course -> course.status() == EnrollmentStatus.REGISTERED)
                .collect(Collectors.groupingBy(LearningRecordResponse::subjectId));
        var subjectsById =
                subjects.stream().collect(Collectors.toMap(PlannedSubjectResponse::subjectId, Function.identity()));
        if (!subjectsById.keySet().containsAll(pendingBySubject.keySet())
                || pendingBySubject.values().stream()
                        .anyMatch(courses ->
                                courses.size() != 1 || courses.getFirst().courseScore4() != null))
            return response.message(
                            "Lượt đang học không khớp duy nhất với CTĐT/kết quả; cần đối soát trước khi lập kế hoạch.")
                    .build();
        var remainingCourses = new ArrayList<RemainingCourseResponse>();
        for (var subject : subjects.stream()
                .sorted(Comparator.comparing(PlannedSubjectResponse::subjectCode))
                .toList()) {
            checkInterrupted();
            var previous = latestBySubject.get(subject.subjectId());
            var pending = pendingBySubject.getOrDefault(subject.subjectId(), List.of());
            if (previous != null && previous.passed()) {
                if (!pending.isEmpty())
                    return response.message(
                                    "Có lượt đang học lại môn đã đạt; hệ thống chưa hỗ trợ kế hoạch cải thiện điểm.")
                            .build();
                continue;
            }
            boolean belongsToPlan = subject.subjectType() == SubjectType.REQUIRED
                    || selectedElectiveIds.contains(subject.subjectId())
                    || !pending.isEmpty();
            if (!belongsToPlan) continue;
            // Kết quả đã ẩn vẫn có thể chặn đăng ký lại; không tự đề xuất học cải thiện trái quy tắc đăng ký.
            if (passedThroughToday.contains(subject.subjectId()))
                return response.message(
                                "Môn đã có kết quả đạt trong lịch sử nhưng thiếu lượt tính GPA tương ứng; cần đối soát dữ liệu trước.")
                        .build();
            var registered = pending.isEmpty() ? null : pending.getFirst();
            remainingCourses.add(new RemainingCourseResponse(
                    subject.subjectId(),
                    subject.subjectCode(),
                    subject.subjectName(),
                    subject.subjectType().name(),
                    registered == null ? subject.credits() : registered.credits(),
                    registered == null ? null : registered.enrollmentId(),
                    previous == null ? null : previous.enrollmentId(),
                    previous == null ? null : previous.credits(),
                    previous == null ? null : previous.courseScore4()));
        }
        response.remainingCourses(List.copyOf(remainingCourses));
        if (student.targetGpa() == null)
            return response.status(GraduationGoalStatus.TARGET_NOT_SET)
                    .message("Chưa đặt GPA mục tiêu tốt nghiệp. Hãy cập nhật targetGpa tại Profile.")
                    .build();
        if (student.targetGpa().signum() < 0 || student.targetGpa().compareTo(BigDecimal.valueOf(4)) > 0)
            return response.message("Mục tiêu GPA đã lưu nằm ngoài thang hệ bốn; cần cập nhật Profile.")
                    .build();
        var gradeScale = gradeScaleFacade.findCurrentGradeScale();
        BigDecimal maximumGrade4 = gradeScale.bands().stream()
                .map(CourseGradeScaleResponse.GradeBandResponse::grade4)
                .max(BigDecimal::compareTo)
                .orElseThrow();
        var analysis = GraduationGoalPolicy.analyze(
                gradedAttempts,
                remainingCourses.stream()
                        .map(course -> new GraduationGoalPolicy.RemainingCourse(course.subjectId(), course.credits()))
                        .toList(),
                student.targetGpa(),
                maximumGrade4);
        response.remainingCredits(analysis.remainingCredits())
                .projectedGradedCredits(analysis.projectedGradedCredits())
                .maximumGrade4(maximumGrade4);
        if (analysis.projectedPassedCredits() < curriculum.requiredGraduationCredits())
            return response.status(
                            electives.isEmpty()
                                    ? GraduationGoalStatus.DATA_INCOMPLETE
                                    : GraduationGoalStatus.NEEDS_CLARIFICATION)
                    .message(
                            "Kế hoạch chưa bao phủ tín chỉ yêu cầu ngay cả khi mọi môn còn lại đều đạt. "
                                    + "Hãy bổ sung lựa chọn tự chọn hoặc đối soát CTĐT; không lấy khoảng thiếu tín chỉ làm mẫu số GPA.")
                    .build();
        if (analysis.maximumPossibleGpa() == null)
            return response.message("Chưa có tín chỉ tính GPA trong lịch sử hoặc kế hoạch.")
                    .build();
        return response.status(
                        analysis.meetsTargetAtMaximum()
                                ? GraduationGoalStatus.ANALYZED
                                : GraduationGoalStatus.UNREACHABLE)
                .requiredAverageGrade4(analysis.requiredAverageGrade4())
                .maximumPossibleGpa(analysis.maximumPossibleGpa())
                .meetsTargetAtMaximum(analysis.meetsTargetAtMaximum())
                .message(
                        analysis.meetsTargetAtMaximum()
                                ? "Có thể chạm mục tiêu GPA trong kế hoạch nếu các môn còn lại đạt mức cao nhất. "
                                        + "Mốc trung bình được làm tròn lên sáu chữ số, chỉ tham khảo trước khi phân bổ điểm hợp lệ cho từng môn."
                                : "Ngay cả khi mọi môn còn lại đạt mức cao nhất, GPA sau kế hoạch vẫn dưới mục tiêu. "
                                        + "Kết luận chỉ đúng với kế hoạch và quy tắc hiện hành, không tự đề xuất học cải thiện môn đã đạt.")
                .build();
    }

    private void validateRequest(GraduationGoalRequest request) {
        if (request == null
                || request.electiveCourseReferences() == null
                || request.electiveCourseReferences().size() > GraduationGoalRequest.MAXIMUM_ELECTIVE_REFERENCES
                || request.electiveCourseReferences().stream()
                        .anyMatch(reference -> reference == null || reference.isBlank() || reference.length() > 255))
            throw new StudentAcademicException(ErrorCode.VALIDATION_ERROR);
    }

    private void checkInterrupted() {
        if (Thread.currentThread().isInterrupted()) throw new CancellationException();
    }
}
