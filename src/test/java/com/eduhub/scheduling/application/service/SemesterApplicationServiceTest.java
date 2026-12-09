package com.eduhub.scheduling.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.eduhub.scheduling.api.dto.request.CreateSemesterRequest;
import com.eduhub.scheduling.api.dto.request.SemesterSearchRequest;
import com.eduhub.scheduling.api.dto.request.UpdateSemesterRequest;
import com.eduhub.scheduling.application.exception.SemesterConflictException;
import com.eduhub.scheduling.application.validation.SchedulingRequestValidator;
import com.eduhub.scheduling.domain.enums.ModuleClassStatus;
import com.eduhub.scheduling.domain.enums.SemesterStatus;
import com.eduhub.scheduling.domain.model.ClassSchedule;
import com.eduhub.scheduling.domain.model.ModuleClass;
import com.eduhub.scheduling.domain.model.Room;
import com.eduhub.scheduling.domain.model.Semester;
import com.eduhub.scheduling.domain.repository.ClassScheduleRepository;
import com.eduhub.scheduling.domain.repository.ModuleClassRepository;
import com.eduhub.scheduling.domain.repository.SemesterRepository;
import com.eduhub.scheduling.domain.repository.TimetablePlanRepository;
import com.eduhub.scheduling.infrastructure.persistence.TimetablePlanCodec;
import com.eduhub.shared.config.TimeConfig;
import com.eduhub.shared.exception.BaseException;
import com.eduhub.shared.exception.ErrorCode;
import jakarta.validation.Validation;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

@ExtendWith(MockitoExtension.class)
class SemesterApplicationServiceTest {
    private static final SchedulingRequestValidator REQUEST_VALIDATOR = new SchedulingRequestValidator(
            Validation.buildDefaultValidatorFactory().getValidator());

    // UTC vẫn là 31/08, nhưng ngày nghiệp vụ ở Việt Nam đã là 01/09.
    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-08-31T17:30:00Z"),
            new TimeConfig().applicationClock().getZone());

    @Mock
    private SemesterRepository repository;

    @Mock
    private ModuleClassRepository moduleClassRepository;

    @Mock
    private ClassScheduleRepository classScheduleRepository;

    @Mock
    private TimetablePlanRepository timetablePlanRepository;

    @Mock
    private TimetablePlanCodec timetablePlanCodec;

    private SemesterApplicationService service;

    @BeforeEach
    void setUp() {
        service = new SemesterApplicationService(
                repository,
                moduleClassRepository,
                CLOCK,
                classScheduleRepository,
                timetablePlanRepository,
                timetablePlanCodec,
                REQUEST_VALIDATOR);
    }

    @Test
    void createsTrimmedNameAndGeneratedCodeWithUtcAuditTimes() {
        var request = validRequest();
        request.setSemesterName("  Học kì 1 năm học 2026-2027  ");
        when(repository.saveAndFlush(any(Semester.class))).thenAnswer(invocation -> {
            Semester semester = invocation.getArgument(0);
            semester.setId(1L);
            return semester;
        });

        var result = service.createSemester(request);

        assertThat(result.getId()).isEqualTo(1L);
        assertThat(result.getSemesterName()).isEqualTo("Học kì 1 năm học 2026-2027");
        assertThat(result.getSemesterCode()).isEqualTo("HK1_2026_2027");
        assertThat(result.getStatus()).isEqualTo(SemesterStatus.ONGOING);
        assertThat(result.getIsLocked()).isFalse();
        var captor = ArgumentCaptor.forClass(Semester.class);
        verify(repository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().isDeleted()).isFalse();
        assertThat(captor.getValue().getCreatedAt()).isEqualTo(LocalDateTime.parse("2026-08-31T17:30:00"));
        assertThat(captor.getValue().getUpdatedAt()).isEqualTo(captor.getValue().getCreatedAt());
    }

    @ParameterizedTest
    @CsvSource({"2026-09-15,true", "2026-09-16,false"})
    void appliesRoundedTwoThirdsThresholdOfLatestSemester(LocalDate latestEnd, boolean allowed) {
        var latest = semester(LocalDate.parse("2026-08-01"), latestEnd);
        when(repository.findFirstByDeletedFalseOrderByStartDateDescIdDesc()).thenReturn(Optional.of(latest));
        var request = validRequest();
        request.setStartDate(LocalDate.parse("2027-01-11"));
        request.setEndDate(LocalDate.parse("2027-06-30"));
        if (!allowed) {
            assertThatThrownBy(() -> service.createSemester(request))
                    .isInstanceOfSatisfying(SemesterConflictException.class, exception -> {
                        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.SEMESTER_CREATION_TOO_EARLY);
                        assertThat(exception.getErrors()).singleElement().satisfies(error -> {
                            assertThat(error.getField()).isEqualTo("earliestCreationDate");
                            assertThat(error.getMessage()).isEqualTo("2026-09-02");
                        });
                    });
            verify(repository, never()).saveAndFlush(any());
            return;
        }
        when(repository.saveAndFlush(any(Semester.class))).thenAnswer(invocation -> invocation.getArgument(0));
        assertThat(service.createSemester(request).getStartDate()).isEqualTo(request.getStartDate());
        var ordering = org.mockito.Mockito.inOrder(repository);
        ordering.verify(repository).lockSemesterCalendar(org.mockito.ArgumentMatchers.anyLong());
        ordering.verify(repository).findFirstByDeletedFalseOrderByStartDateDescIdDesc();
        ordering.verify(repository).saveAndFlush(any(Semester.class));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "HK_1 - 2026-2027",
                "Học kì 0 năm học 2026-2027",
                "Học kì 01 năm học 2026-2027",
                "Học kì 1 năm học 2026-2028",
                "Học kì 1 năm học 0000-0001"
            })
    void rejectsInvalidNameAndNonConsecutiveAcademicYears(String name) {
        var request = validRequest();
        request.setSemesterName(name);

        assertBusinessError(() -> service.createSemester(request), ErrorCode.INVALID_SEMESTER_NAME);
        verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @CsvSource({"2026-09-01,2026-09-01", "2026-09-02,2026-09-01"})
    void rejectsEqualOrReversedStudyDates(LocalDate start, LocalDate end) {
        var request = validRequest();
        request.setStartDate(start);
        request.setEndDate(end);

        assertBusinessError(() -> service.createSemester(request), ErrorCode.INVALID_SEMESTER_DATES);
        verifyNoInteractions(repository);
    }

    @Test
    void rejectsMissingRegistrationDateFromDirectCallBeforeLockingCalendar() {
        var request = validRequest();
        request.setRegistrationEnd(null);

        assertBusinessError(() -> service.createSemester(request), ErrorCode.VALIDATION_ERROR);
        verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @CsvSource({"2026-08-20,2026-08-20", "2026-08-21,2026-08-20", "2026-08-20,2026-09-01", "2026-08-20,2026-09-02"})
    void rejectsInvalidRegistrationOrderOrClosingOnOrAfterStart(LocalDate open, LocalDate close) {
        var request = validRequest();
        request.setRegistrationStart(open);
        request.setRegistrationEnd(close);

        assertBusinessError(() -> service.createSemester(request), ErrorCode.INVALID_REGISTRATION_PERIOD);
        verifyNoInteractions(repository);
    }

    @Test
    void rejectsDuplicateNameIncludingSoftDeletedNames() {
        when(repository.existsBySemesterName("Học kì 1 năm học 2026-2027")).thenReturn(true);

        assertBusinessError(() -> service.createSemester(validRequest()), ErrorCode.DUPLICATE_SEMESTER_NAME);
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void studyConflictIncludesSemesterNameAndDatesAndDoesNotSave() {
        var conflict = semester(LocalDate.parse("2026-08-01"), LocalDate.parse("2026-09-01"));
        conflict.setSemesterName("Học kì 3 năm học 2025-2026");
        when(repository.findAll(ArgumentMatchers.<Specification<Semester>>any(), eq(Sort.by("id"))))
                .thenReturn(List.of(conflict));

        assertThatThrownBy(() -> service.createSemester(validRequest()))
                .isInstanceOfSatisfying(SemesterConflictException.class, exception -> {
                    assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.SEMESTER_DATE_OVERLAP);
                    assertThat(exception.getErrors()).singleElement().satisfies(error -> {
                        assertThat(error.getField()).isEqualTo("studyPeriod");
                        assertThat(error.getMessage())
                                .contains("Học kì 3 năm học 2025-2026", "2026-08-01", "2026-09-01");
                    });
                });
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void registrationConflictIsCheckedSeparatelyAndDoesNotSave() {
        var conflict = semester(LocalDate.parse("2027-01-01"), LocalDate.parse("2027-05-01"));
        conflict.setSemesterName("Học kì 2 năm học 2026-2027");

        when(repository.findAll(ArgumentMatchers.<Specification<Semester>>any(), eq(Sort.by("id"))))
                .thenReturn(List.of())
                .thenReturn(List.of(conflict));

        assertThatThrownBy(() -> service.createSemester(validRequest()))
                .isInstanceOfSatisfying(SemesterConflictException.class, exception -> {
                    assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.SEMESTER_REGISTRATION_OVERLAP);
                    assertThat(exception.getErrors()).singleElement().satisfies(error -> {
                        assertThat(error.getField()).isEqualTo("registrationPeriod");
                        assertThat(error.getMessage())
                                .contains("Học kì 2 năm học 2026-2027", "2026-08-10", "2026-08-20");
                    });
                });
        verify(repository, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @CsvSource({
        "2026-09-02,2026-12-31,UPCOMING",
        "2026-09-01,2026-12-31,ONGOING",
        "2026-06-01,2026-09-01,ONGOING",
        "2026-06-01,2026-08-31,ENDED"
    })
    void derivesStatusInVietnamIncludingBothStudyBoundaryDays(LocalDate start, LocalDate end, SemesterStatus expected) {
        when(repository.findByIdAndDeletedFalse(1L)).thenReturn(Optional.of(semester(start, end)));

        assertThat(service.getSemesterById(1L).getStatus()).isEqualTo(expected);
    }

    @Test
    void updatesNameCodeAndDatesWhilePreservingIdentityAndSemesterLock() {
        var semester = semester(LocalDate.parse("2026-09-01"), LocalDate.parse("2026-12-31"));
        semester.setLocked(true);
        semester.setCreatedAt(LocalDateTime.parse("2026-07-01T00:00:00"));
        when(repository.findForUpdateByIdAndDeletedFalse(1L)).thenReturn(Optional.of(semester));
        when(repository.saveAndFlush(semester)).thenReturn(semester);
        var request = validUpdate();
        request.setSemesterName("Học kì 2 năm học 2026-2027");

        var result = service.updateSemester(1L, request);

        assertThat(result.getId()).isEqualTo(1L);
        assertThat(result.getSemesterCode()).isEqualTo("HK2_2026_2027");
        assertThat(result.getIsLocked()).isTrue();
        assertThat(semester.getCreatedAt()).isEqualTo(LocalDateTime.parse("2026-07-01T00:00:00"));
        verify(repository).existsBySemesterNameAndIdNot("Học kì 2 năm học 2026-2027", 1L);
    }

    @Test
    void preservesLegacyCodeWhenChangingDatesWithoutRenamingTheSemester() {
        var semester = semester(LocalDate.parse("2026-09-01"), LocalDate.parse("2026-12-31"));
        when(repository.findForUpdateByIdAndDeletedFalse(1L)).thenReturn(Optional.of(semester));
        when(repository.saveAndFlush(semester)).thenReturn(semester);
        var request = validUpdate();
        request.setStartDate(LocalDate.parse("2026-09-02"));

        var result = service.updateSemester(1L, request);

        assertThat(result.getStartDate()).isEqualTo(request.getStartDate());
        assertThat(result.getSemesterCode()).isEqualTo("HK_1_2026_2027");
    }

    @Test
    void rejectsDuplicateNameOnUpdateWithoutChangingEntity() {
        var semester = semester(LocalDate.parse("2026-09-01"), LocalDate.parse("2026-12-31"));
        when(repository.findForUpdateByIdAndDeletedFalse(1L)).thenReturn(Optional.of(semester));
        when(repository.existsBySemesterNameAndIdNot("Học kì 2 năm học 2026-2027", 1L))
                .thenReturn(true);
        var request = validUpdate();
        request.setSemesterName("Học kì 2 năm học 2026-2027");

        assertBusinessError(() -> service.updateSemester(1L, request), ErrorCode.DUPLICATE_SEMESTER_NAME);
        assertThat(semester.getSemesterName()).isEqualTo("Học kì 1 năm học 2026-2027");
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void cannotReopenAnEndedSemesterBySupplyingFutureDates() {
        var semester = semester(LocalDate.parse("2026-06-01"), LocalDate.parse("2026-08-31"));
        when(repository.findForUpdateByIdAndDeletedFalse(1L)).thenReturn(Optional.of(semester));

        assertBusinessError(() -> service.updateSemester(1L, validUpdate()), ErrorCode.SEMESTER_ENDED);
        assertThat(semester.getEndDate()).isEqualTo(LocalDate.parse("2026-08-31"));
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void missingOrDeletedSemesterReturnsNotFoundForReadAndUpdate() {
        assertBusinessError(() -> service.getSemesterById(1L), ErrorCode.SEMESTER_NOT_FOUND);
        assertBusinessError(() -> service.updateSemester(1L, validUpdate()), ErrorCode.SEMESTER_NOT_FOUND);
    }

    @Test
    void searchReturnsPaginationAndCalculatedStatus() {
        var request = new SemesterSearchRequest();
        request.setPage(1);
        request.setSize(1);
        var pageable = PageRequest.of(1, 1, Sort.by(Sort.Direction.DESC, "startDate", "id"));
        var semester = semester(LocalDate.parse("2026-09-01"), LocalDate.parse("2026-12-31"));
        when(repository.findAll(ArgumentMatchers.<Specification<Semester>>any(), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of(semester), pageable, 3));

        var result = service.searchSemesters(request);

        assertThat(result.getPageNumber()).isEqualTo(1);
        assertThat(result.getTotalElements()).isEqualTo(3);
        assertThat(result.isLast()).isFalse();
        assertThat(result.getContent()).singleElement().satisfies(item -> assertThat(item.getStatus())
                .isEqualTo(SemesterStatus.ONGOING));
    }

    @Test
    void changingStudyDatesWithNonCancelledClassesRequiresConfirmationBeforeMutation() {
        var semester = semester(LocalDate.parse("2026-09-01"), LocalDate.parse("2026-12-31"));
        when(repository.findForUpdateByIdAndDeletedFalse(1L)).thenReturn(Optional.of(semester));
        when(moduleClassRepository.existsBySemester_IdAndStatusNot(1L, ModuleClassStatus.CANCELLED))
                .thenReturn(true);
        var request = validUpdate();
        request.setEndDate(LocalDate.parse("2027-01-05"));

        assertBusinessError(
                () -> service.updateSemester(1L, request), ErrorCode.SEMESTER_DATE_CHANGE_CONFIRMATION_REQUIRED);
        assertThat(semester.getEndDate()).isEqualTo(LocalDate.parse("2026-12-31"));
        verify(repository, never()).saveAndFlush(any());

        request.setConfirmDateChange(true);
        when(repository.saveAndFlush(semester)).thenReturn(semester);
        assertThat(service.updateSemester(1L, request).getEndDate()).isEqualTo(LocalDate.parse("2027-01-05"));
    }

    private void assertBusinessError(org.assertj.core.api.ThrowableAssert.ThrowingCallable action, ErrorCode error) {
        assertThatThrownBy(action)
                .isInstanceOfSatisfying(BaseException.class, exception -> assertThat(exception.getErrorCode())
                        .isEqualTo(error));
    }

    @Test
    void confirmedDateChangeStillCannotCutOffExistingTeachingSessions() {
        var semester = semester(LocalDate.parse("2026-09-01"), LocalDate.parse("2026-12-31"));
        when(repository.findForUpdateByIdAndDeletedFalse(1L)).thenReturn(Optional.of(semester));
        var moduleClass = ModuleClass.builder()
                .semester(semester)
                .status(ModuleClassStatus.SCHEDULED)
                .build();
        moduleClass.setId(101L);
        when(moduleClassRepository.findAllBySemester_IdOrderByIdAsc(1L)).thenReturn(List.of(moduleClass));
        var room = Room.builder().build();
        room.setId(501L);
        var schedule = ClassSchedule.builder()
                .moduleClass(moduleClass)
                .room(room)
                .dayOfWeek(4)
                .lessonOrderStart(1)
                .lessonOrderEnd(3)
                .startDate(LocalDate.parse("2026-12-30"))
                .endDate(LocalDate.parse("2026-12-30"))
                .build();
        when(classScheduleRepository.findAll(ArgumentMatchers.<Specification<ClassSchedule>>any(), any(Sort.class)))
                .thenReturn(List.of(schedule));
        var request = validUpdate();
        request.setEndDate(LocalDate.parse("2026-12-01"));
        request.setConfirmDateChange(true);
        assertBusinessError(() -> service.updateSemester(1L, request), ErrorCode.TIMETABLE_SCHEDULE_IN_USE);
        assertThat(semester.getEndDate()).isEqualTo(LocalDate.parse("2026-12-31"));
        verify(repository, never()).saveAndFlush(any());
    }

    private CreateSemesterRequest validRequest() {
        var request = new CreateSemesterRequest();
        request.setSemesterName("Học kì 1 năm học 2026-2027");
        request.setStartDate(LocalDate.parse("2026-09-01"));
        request.setEndDate(LocalDate.parse("2026-12-31"));
        request.setRegistrationStart(LocalDate.parse("2026-08-10"));
        request.setRegistrationEnd(LocalDate.parse("2026-08-20"));
        return request;
    }

    @Test
    void cannotChangeRegistrationDatesWhenAnyClassHasBeenPublishedOrClosed() {
        var semester = semester(LocalDate.parse("2026-09-01"), LocalDate.parse("2026-12-31"));
        when(repository.findForUpdateByIdAndDeletedFalse(1L)).thenReturn(Optional.of(semester));
        when(moduleClassRepository.existsBySemester_IdAndStatusInAndDeletedFalse(
                        1L, List.of(ModuleClassStatus.OPEN, ModuleClassStatus.CLOSED, ModuleClassStatus.COMPLETED)))
                .thenReturn(true);
        var request = validUpdate();
        request.setRegistrationEnd(LocalDate.parse("2026-08-21"));
        assertBusinessError(() -> service.updateSemester(1L, request), ErrorCode.REGISTRATION_PERIOD_IN_USE);
        assertThat(semester.getRegistrationEnd()).isEqualTo(LocalDate.parse("2026-08-20"));
        verify(repository, never()).saveAndFlush(any());
    }

    private UpdateSemesterRequest validUpdate() {
        var request = new UpdateSemesterRequest();
        request.setSemesterName("Học kì 1 năm học 2026-2027");
        request.setStartDate(LocalDate.parse("2026-09-01"));
        request.setEndDate(LocalDate.parse("2026-12-31"));
        request.setRegistrationStart(LocalDate.parse("2026-08-10"));
        request.setRegistrationEnd(LocalDate.parse("2026-08-20"));
        return request;
    }

    private Semester semester(LocalDate start, LocalDate end) {
        var semester = Semester.builder()
                .semesterName("Học kì 1 năm học 2026-2027")
                .semesterCode("HK_1_2026_2027")
                .startDate(start)
                .endDate(end)
                .registrationStart(LocalDate.parse("2026-08-10"))
                .registrationEnd(LocalDate.parse("2026-08-20"))
                .build();
        semester.setId(1L);
        return semester;
    }
}
