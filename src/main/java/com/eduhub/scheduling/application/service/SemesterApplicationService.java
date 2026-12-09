package com.eduhub.scheduling.application.service;

import com.eduhub.scheduling.api.dto.request.CreateSemesterRequest;
import com.eduhub.scheduling.api.dto.request.SemesterSearchRequest;
import com.eduhub.scheduling.api.dto.request.UpdateSemesterRequest;
import com.eduhub.scheduling.api.dto.response.SemesterResponse;
import com.eduhub.scheduling.api.mapper.SemesterResponseMapper;
import com.eduhub.scheduling.application.exception.SemesterConflictException;
import com.eduhub.scheduling.application.exception.SemesterException;
import com.eduhub.scheduling.application.specification.ClassScheduleSpecification;
import com.eduhub.scheduling.application.specification.SemesterSpecification;
import com.eduhub.scheduling.application.validation.SchedulingRequestValidator;
import com.eduhub.scheduling.domain.enums.ModuleClassStatus;
import com.eduhub.scheduling.domain.enums.TimetablePlanState;
import com.eduhub.scheduling.domain.model.ModuleClass;
import com.eduhub.scheduling.domain.model.Semester;
import com.eduhub.scheduling.domain.model.TimetableAllocation;
import com.eduhub.scheduling.domain.policy.SemesterPolicy;
import com.eduhub.scheduling.domain.policy.TimetablePolicy;
import com.eduhub.scheduling.domain.repository.ClassScheduleRepository;
import com.eduhub.scheduling.domain.repository.ModuleClassRepository;
import com.eduhub.scheduling.domain.repository.SemesterRepository;
import com.eduhub.scheduling.domain.repository.TimetablePlanRepository;
import com.eduhub.scheduling.infrastructure.persistence.TimetablePlanCodec;
import com.eduhub.shared.common.FieldErrorDetail;
import com.eduhub.shared.common.PageResponse;
import com.eduhub.shared.exception.ErrorCode;
import com.eduhub.shared.mapper.PageMapper;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Slf4j
@RequiredArgsConstructor
public class SemesterApplicationService {
    // Khóa tư vấn dành riêng cho mọi thay đổi lịch kỳ học trong EduHub.
    private static final long SEMESTER_CALENDAR_LOCK_KEY = 0x4544554855420001L;
    private final SemesterRepository semesterRepository;
    private final ModuleClassRepository moduleClassRepository;
    private final Clock clock;
    private final ClassScheduleRepository classScheduleRepository;
    private final TimetablePlanRepository timetablePlanRepository;
    private final TimetablePlanCodec timetablePlanCodec;
    private final SchedulingRequestValidator requestValidator;

    @Transactional
    public SemesterResponse createSemester(CreateSemesterRequest request) {

        // chuẩn hóa lại tên kì học
        String semesterName = SemesterPolicy.normalizeSemesterName(request == null ? null : request.getSemesterName());
        requestValidator.requireValidRequest(request, () -> new SemesterException(ErrorCode.VALIDATION_ERROR));

        // vaidate nghiệp vụ
        SemesterPolicy.requireValidDateOrder(
                request.getStartDate(),
                request.getEndDate(),
                request.getRegistrationStart(),
                request.getRegistrationEnd());

        semesterRepository.lockSemesterCalendar(SEMESTER_CALENDAR_LOCK_KEY);

        // check trùng tên
        if (semesterRepository.existsBySemesterName(semesterName)) {
            throw new SemesterException(ErrorCode.DUPLICATE_SEMESTER_NAME);
        }

        // check khoảng thời gian chồng lấn
        requireNonOverlappingPeriods(
                request.getStartDate(),
                request.getEndDate(),
                request.getRegistrationStart(),
                request.getRegistrationEnd(),
                null);

        requireNextSemesterAllowed(request.getStartDate());

        // ghi xuống database (ép ghi ngay)
        Semester savedSemester = semesterRepository.saveAndFlush(buildSemester(semesterName, request));
        logChange("Tạo", savedSemester);

        return SemesterResponseMapper.toResponse(savedSemester, LocalDate.now(clock));
    }

    private Semester buildSemester(String semesterName, CreateSemesterRequest request) {
        // tạo entity
        Semester semester = Semester.builder()
                .semesterName(semesterName)
                .semesterCode(SemesterPolicy.generateSemesterCode(semesterName))
                .startDate(request.getStartDate())
                .endDate(request.getEndDate())
                .registrationStart(request.getRegistrationStart())
                .registrationEnd(request.getRegistrationEnd())
                .build();

        LocalDateTime createdAt = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        semester.setCreatedAt(createdAt);
        semester.setUpdatedAt(createdAt);

        return semester;
    }

    private void requireNextSemesterAllowed(LocalDate requestedStartDate) {
        var latestSemester = semesterRepository.findFirstByDeletedFalseOrderByStartDateDescIdDesc();
        if (latestSemester.isEmpty()) return;

        var semester = latestSemester.get();
        if (!requestedStartDate.isAfter(semester.getEndDate()))
            throw new SemesterConflictException(
                    ErrorCode.SEMESTER_MUST_FOLLOW_LATEST,
                    List.of(new FieldErrorDetail(
                            "startDate", semester.getEndDate().plusDays(1).toString())));

        var earliestCreationDate =
                SemesterPolicy.earliestNextSemesterCreationDate(semester.getStartDate(), semester.getEndDate());
        if (LocalDate.now(clock).isBefore(earliestCreationDate))
            throw new SemesterConflictException(
                    ErrorCode.SEMESTER_CREATION_TOO_EARLY,
                    List.of(new FieldErrorDetail("earliestCreationDate", earliestCreationDate.toString())));
    }

    @Transactional
    public SemesterResponse updateSemester(Long semesterId, UpdateSemesterRequest request) {
        semesterRepository.lockSemesterCalendar(SEMESTER_CALENDAR_LOCK_KEY);

        Semester semester = semesterRepository
                .findForUpdateByIdAndDeletedFalse(semesterId)
                .orElseThrow(() -> new SemesterException(ErrorCode.SEMESTER_NOT_FOUND));

        // Kì này end rồi thì không cho cập nhật ?
        LocalDate today = LocalDate.now(clock);
        if (today.isAfter(semester.getEndDate())) {
            throw new SemesterException(ErrorCode.SEMESTER_ENDED);
        }

        String semesterName = requireAvailableSemesterUpdate(semesterId, request);

        // Kiểm tra mọi ảnh hưởng trước khi sửa instance kỳ học đang được quản lý.
        requireDateChangesAllowed(semesterId, semester, request);

        // cập nhật field
        if (!semesterName.equals(semester.getSemesterName())) {
            semester.setSemesterName(semesterName);
            semester.setSemesterCode(SemesterPolicy.generateSemesterCode(semesterName));
        }
        semester.setStartDate(request.getStartDate());
        semester.setEndDate(request.getEndDate());
        semester.setRegistrationStart(request.getRegistrationStart());
        semester.setRegistrationEnd(request.getRegistrationEnd());
        semester.setUpdatedAt(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));

        // ghi xuống database
        Semester savedSemester = semesterRepository.saveAndFlush(semester);
        logChange("Cập nhật", savedSemester);

        return SemesterResponseMapper.toResponse(savedSemester, today);
    }

    @Transactional(readOnly = true)
    public SemesterResponse getSemesterById(Long semesterId) {

        Semester semester = semesterRepository
                .findByIdAndDeletedFalse(semesterId)
                .orElseThrow(() -> new SemesterException(ErrorCode.SEMESTER_NOT_FOUND));

        LocalDate today = LocalDate.now(clock);
        return SemesterResponseMapper.toResponse(semester, today);
    }

    @Transactional(readOnly = true)
    public PageResponse<SemesterResponse> searchSemesters(SemesterSearchRequest request) {
        requestValidator.requireValidRequest(request, () -> new SemesterException(ErrorCode.VALIDATION_ERROR));
        LocalDate today = LocalDate.now(clock);

        var pageable =
                PageRequest.of(request.getPage(), request.getSize(), Sort.by(Sort.Direction.DESC, "startDate", "id"));

        var semesters = semesterRepository.findAll(SemesterSpecification.search(request, today), pageable);

        return PageMapper.toPageResponse(semesters.map(semester -> SemesterResponseMapper.toResponse(semester, today)));
    }

    private void requireNonOverlappingPeriods(
            LocalDate startDate,
            LocalDate endDate,
            LocalDate registrationStart,
            LocalDate registrationEnd,
            Long excludedSemesterId) {
        List<Semester> studyConflicts = semesterRepository.findAll(
                SemesterSpecification.overlappingStudyPeriod(startDate, endDate, excludedSemesterId), Sort.by("id"));
        if (!studyConflicts.isEmpty()) {
            throw new SemesterConflictException(
                    ErrorCode.SEMESTER_DATE_OVERLAP,
                    studyConflicts.stream()
                            .map(semester -> new FieldErrorDetail(
                                    "studyPeriod",
                                    semester.getSemesterName() + " (" + semester.getStartDate() + " - "
                                            + semester.getEndDate() + ")"))
                            .toList());
        }
        List<Semester> registrationConflicts = semesterRepository.findAll(
                SemesterSpecification.overlappingRegistrationPeriod(
                        registrationStart, registrationEnd, excludedSemesterId),
                Sort.by("id"));
        if (!registrationConflicts.isEmpty()) {
            throw new SemesterConflictException(
                    ErrorCode.SEMESTER_REGISTRATION_OVERLAP,
                    registrationConflicts.stream()
                            .map(semester -> new FieldErrorDetail(
                                    "registrationPeriod",
                                    semester.getSemesterName() + " (" + semester.getRegistrationStart() + " - "
                                            + semester.getRegistrationEnd() + ")"))
                            .toList());
        }
    }

    private void logChange(String action, Semester semester) {
        log.info(
                "{} kỳ học: id={}, code={}, startDate={}, endDate={}, registrationStart={}, registrationEnd={}",
                action,
                semester.getId(),
                semester.getSemesterCode(),
                semester.getStartDate(),
                semester.getEndDate(),
                semester.getRegistrationStart(),
                semester.getRegistrationEnd());
    }

    private String requireAvailableSemesterUpdate(Long semesterId, UpdateSemesterRequest request) {
        // chuẩn hóa tên
        String semesterName = SemesterPolicy.normalizeSemesterName(request == null ? null : request.getSemesterName());
        requestValidator.requireValidRequest(request, () -> new SemesterException(ErrorCode.VALIDATION_ERROR));

        // validate nghiệp vụ cho ngày
        SemesterPolicy.requireValidDateOrder(
                request.getStartDate(),
                request.getEndDate(),
                request.getRegistrationStart(),
                request.getRegistrationEnd());

        // check trùng tên
        if (semesterRepository.existsBySemesterNameAndIdNot(semesterName, semesterId)) {
            throw new SemesterException(ErrorCode.DUPLICATE_SEMESTER_NAME);
        }

        // check khoảng thời gian chồng lấn
        requireNonOverlappingPeriods(
                request.getStartDate(),
                request.getEndDate(),
                request.getRegistrationStart(),
                request.getRegistrationEnd(),
                semesterId);

        return semesterName;
    }

    private void requireDateChangesAllowed(Long semesterId, Semester semester, UpdateSemesterRequest request) {
        // TODO: cần làm rõ tại đây, cho cập nhật khoảng date hay không ? chắc là không
        // check ngày thay đổi
        boolean datesChanged = !semester.getStartDate().equals(request.getStartDate())
                || !semester.getEndDate().equals(request.getEndDate());

        // TODO: đổi ngày đăng kí thì sao ? - ở use-case mở đăng ký

        boolean registrationDatesChanged = !semester.getRegistrationStart().equals(request.getRegistrationStart())
                || !semester.getRegistrationEnd().equals(request.getRegistrationEnd());
        if (registrationDatesChanged
                && moduleClassRepository.existsBySemester_IdAndStatusInAndDeletedFalse(
                        semesterId,
                        List.of(ModuleClassStatus.OPEN, ModuleClassStatus.CLOSED, ModuleClassStatus.COMPLETED)))
            throw new SemesterException(ErrorCode.REGISTRATION_PERIOD_IN_USE);

        // TODO(REGISTRATION_EXTENSION): Gia hạn/mở lại phải có use-case riêng để đồng bộ ngày đăng ký,
        //  trạng thái CLOSED và điều kiện danh sách; đổi ngày đơn thuần không tự mở lại lớp.

        // date chưa bị thay đổi, phải được xác nhận từ client, kì chưa có lớp hoặc có nhưng đã hủy thì mới update được
        if (datesChanged
                && !request.isConfirmDateChange()
                && moduleClassRepository.existsBySemester_IdAndStatusNot(semesterId, ModuleClassStatus.CANCELLED)) {
            throw new SemesterException(ErrorCode.SEMESTER_DATE_CHANGE_CONFIRMATION_REQUIRED);
        }

        if (datesChanged) requireOfficialSchedulesFitDates(semesterId, request);
    }

    private void requireOfficialSchedulesFitDates(Long semesterId, UpdateSemesterRequest request) {
        // Xác nhận đổi ngày không được bỏ qua lịch đã áp dụng hoặc làm sai tuần bắt đầu đợt.
        var classIds = moduleClassRepository.findAllBySemester_IdOrderByIdAsc(semesterId).stream()
                .filter(moduleClass ->
                        !moduleClass.isDeleted() && moduleClass.getStatus() != ModuleClassStatus.CANCELLED)
                .map(ModuleClass::getId)
                .toList();
        if (!classIds.isEmpty()) {
            var schedules = classScheduleRepository.findAll(
                    ClassScheduleSpecification.notDeletedAndModuleClassIdIn(classIds), Sort.by("id"));
            boolean outsideDates = schedules.stream()
                    .flatMap(schedule ->
                            TimetablePolicy.occurrenceDates(TimetableSnapshotService.toExistingSession(schedule))
                                    .stream())
                    .anyMatch(date -> date.isBefore(request.getStartDate()) || date.isAfter(request.getEndDate()));
            if (outsideDates) throw new SemesterException(ErrorCode.TIMETABLE_SCHEDULE_IN_USE);
            var appliedPlan = timetablePlanRepository.findFirstBySemesterIdAndStateAndDeletedFalseOrderByAppliedAtDesc(
                    semesterId, TimetablePlanState.APPLIED);
            if (!schedules.isEmpty() && appliedPlan.isPresent()) {
                var allocation =
                        timetablePlanCodec.read(appliedPlan.get().getAllocationJson(), TimetableAllocation.class);
                if (!TimetablePolicy.firstTeachingMonday(request.getStartDate()).equals(allocation.phaseOneStart()))
                    throw new SemesterException(ErrorCode.TIMETABLE_SCHEDULE_IN_USE);
            }
        }
    }
}
