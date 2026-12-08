package com.eduhub.enrollment.domain.policy;

import com.eduhub.enrollment.application.exception.EnrollmentException;
import com.eduhub.enrollment.domain.enums.EnrollmentStatus;
import com.eduhub.enrollment.domain.enums.RegistrationPeriodStatus;
import com.eduhub.enrollment.domain.model.Enrollment;
import com.eduhub.shared.common.FieldErrorDetail;
import com.eduhub.shared.exception.ErrorCode;
import java.time.LocalDate;
import java.util.*;

/** Các quy tắc thuần; dữ liệu, khóa và transaction do application service cung cấp. */
public final class EnrollmentRegistrationPolicy {
    private EnrollmentRegistrationPolicy() {}

    public static void requireRegistrationWindow(LocalDate start, LocalDate end, boolean locked, LocalDate today) {
        if (resolveRegistrationPeriodStatus(start, end, locked, today) != RegistrationPeriodStatus.OPEN)
            throw new EnrollmentException(ErrorCode.REGISTRATION_CLOSED);
    }

    public static RegistrationPeriodStatus resolveRegistrationPeriodStatus(
            LocalDate start, LocalDate end, boolean locked, LocalDate today) {
        if (locked || today.isAfter(end)) return RegistrationPeriodStatus.CLOSED;

        return today.isBefore(start) ? RegistrationPeriodStatus.PREVIEW : RegistrationPeriodStatus.OPEN;
    }

    public static void requireSubjectAvailable(Long subjectId, List<Enrollment> history) {
        if (history.stream()
                .anyMatch(enrollment -> enrollment.getSubjectId().equals(subjectId)
                        && enrollment.getStatus() == EnrollmentStatus.COMPLETED))
            throw new EnrollmentException(ErrorCode.ENROLLMENT_SUBJECT_COMPLETED);
        if (history.stream()
                .anyMatch(enrollment -> enrollment.getSubjectId().equals(subjectId)
                        && enrollment.getStatus() == EnrollmentStatus.REGISTERED
                        && !enrollment.isDeleted())) throw new EnrollmentException(ErrorCode.ALREADY_ENROLLED);
    }

    public static Set<Long> passedSubjectIds(List<Enrollment> history) {
        Set<Long> passedSubjects = new HashSet<>();
        for (var enrollment : history)
            if (enrollment.getStatus() == EnrollmentStatus.COMPLETED) passedSubjects.add(enrollment.getSubjectId());
        return passedSubjects;
    }

    public static long programSemester(int academicYear, int semesterNumber, int admissionYear) {
        return 2L * (academicYear - (long) admissionYear) + semesterNumber;
    }

    public static boolean isNeededSubject(
            int recommendedSemester, long programSemester, boolean isRequired, boolean hasFailedAttempt) {
        return programSemester >= 1
                && (recommendedSemester == programSemester
                        || (isRequired && recommendedSemester < programSemester)
                        || hasFailedAttempt);
    }

    public static boolean isAdvanceSubject(int recommendedSemester, long programSemester) {
        return programSemester >= 1 && recommendedSemester == programSemester + 1;
    }

    public static Set<Long> failedSubjectIds(List<Enrollment> history) {
        Set<Long> failedSubjectIds = new HashSet<>();
        for (var enrollment : history)
            if (!enrollment.isDeleted() && enrollment.getStatus() == EnrollmentStatus.FAILED)
                failedSubjectIds.add(enrollment.getSubjectId());
        return failedSubjectIds;
    }

    public static boolean isActiveRegistration(Enrollment enrollment) {
        return !enrollment.isDeleted() && enrollment.getStatus() == EnrollmentStatus.REGISTERED;
    }

    public static boolean isRegistrationResult(Enrollment enrollment) {
        return !enrollment.isDeleted() && enrollment.getStatus() != EnrollmentStatus.DROPPED;
    }

    public static int registeredCredits(List<Enrollment> history, Long semesterId) {
        return history.stream()
                .filter(enrollment -> semesterId.equals(enrollment.getSemesterId()) && isActiveRegistration(enrollment))
                .mapToInt(Enrollment::getCredits)
                .sum();
    }

    public static void requireWithinCreditLimit(int registeredCredits, int subjectCredits, int maximumCredits) {
        if ((long) registeredCredits + subjectCredits > maximumCredits)
            throw new EnrollmentException(
                    ErrorCode.ENROLLMENT_CREDIT_LIMIT_EXCEEDED,
                    List.of(new FieldErrorDetail(
                            "moduleClassId",
                            "Tổng tín chỉ sau đăng ký: " + ((long) registeredCredits + subjectCredits)
                                    + "; giới hạn tối đa: " + maximumCredits)));
    }

    public static List<String> minimumCreditWarnings(int registeredCredits, int minimumCredits) {
        return registeredCredits < minimumCredits
                ? List.of("Tổng tín chỉ đã đăng ký: " + registeredCredits + "; chưa đạt mức tối thiểu " + minimumCredits
                        + ".")
                : List.of();
    }
}
