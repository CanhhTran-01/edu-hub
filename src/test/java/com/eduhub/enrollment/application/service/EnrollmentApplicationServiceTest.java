package com.eduhub.enrollment.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.eduhub.curriculum.api.dto.response.*;
import com.eduhub.curriculum.api.dto.response.CurriculumResponse;
import com.eduhub.curriculum.api.dto.response.CurriculumSubjectResponse;
import com.eduhub.curriculum.api.dto.response.SubjectResponse;
import com.eduhub.curriculum.api.dto.response.SubjectSimpleResponse;
import com.eduhub.curriculum.application.facade.CurriculumFacade;
import com.eduhub.curriculum.domain.enums.SubjectType;
import com.eduhub.curriculum.domain.enums.TrainingType;
import com.eduhub.enrollment.api.dto.request.RegisterModuleClassRequest;
import com.eduhub.enrollment.api.dto.response.StudentRegistrationPageResponse.RegistrationSubjectResponse;
import com.eduhub.enrollment.api.dto.response.StudentRegistrationScheduleOptionsResponse.ScheduleOptionSubjectResponse;
import com.eduhub.enrollment.application.exception.EnrollmentException;
import com.eduhub.enrollment.domain.enums.EnrollmentStatus;
import com.eduhub.enrollment.domain.enums.RegistrationPeriodStatus;
import com.eduhub.enrollment.domain.model.Enrollment;
import com.eduhub.enrollment.domain.repository.EnrollmentRepository;
import com.eduhub.enrollment.infrastructure.config.EnrollmentRegistrationSettings;
import com.eduhub.identity.api.dto.response.UserInfoResponse;
import com.eduhub.identity.application.facade.IdentityFacade;
import com.eduhub.people.api.dto.response.EnrollmentStudentResponse;
import com.eduhub.people.application.facade.PeopleFacade;
import com.eduhub.people.domain.enums.StudentActivityStatus;
import com.eduhub.scheduling.api.dto.response.*;
import com.eduhub.scheduling.api.dto.response.ClassScheduleResponse;
import com.eduhub.scheduling.api.dto.response.ModuleClassResponse;
import com.eduhub.scheduling.api.dto.response.SemesterResponse;
import com.eduhub.scheduling.application.facade.SchedulingFacade;
import com.eduhub.scheduling.domain.enums.ModuleClassStatus;
import com.eduhub.shared.exception.ErrorCode;
import com.eduhub.shared.systemconfig.SystemConfigTestData;
import com.eduhub.shared.systemconfig.application.service.SystemConfigService;
import com.eduhub.shared.systemconfig.domain.enums.SystemConfigKey;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.oauth2.jwt.Jwt;

@ExtendWith(MockitoExtension.class)
class EnrollmentApplicationServiceTest {
    private static final ValidatorFactory VALIDATOR_FACTORY = Validation.buildDefaultValidatorFactory();

    @Mock
    EnrollmentRepository enrollmentRepository;

    @Mock
    IdentityFacade identityFacade;

    @Mock
    PeopleFacade.Enrollment peopleFacade;

    @Mock
    CurriculumFacade.Catalog curriculumCatalog;

    @Mock
    CurriculumFacade.Registration curriculumRegistration;

    @Mock
    SchedulingFacade.Registration schedulingFacade;

    private final EnrollmentRegistrationSettings settings = new EnrollmentRegistrationSettings();
    private final Clock clock = Clock.fixed(Instant.parse("2026-08-31T17:30:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));
    private final Jwt principal =
            Jwt.withTokenValue("token").header("alg", "HS256").subject("sv").build();
    private EnrollmentApplicationService service;
    private final SystemConfigService systemConfigService = SystemConfigTestData.configuredService();
    private final EnrollmentStudentResponse student = new EnrollmentStudentResponse(
            10L, "SV10", "Sinh viên", 1L, 2L, TrainingType.CHINH_QUY, 2026, StudentActivityStatus.STUDYING);

    @BeforeEach
    void setUp() {
        // Các con số dưới đây chỉ là quy chế của tình huống unit test, không phải mặc định runtime.
        settings.setFirstSupportedAdmissionYear(2026);
        service = new EnrollmentApplicationService(
                enrollmentRepository,
                identityFacade,
                peopleFacade,
                curriculumCatalog,
                curriculumRegistration,
                schedulingFacade,
                settings,
                systemConfigService,
                clock,
                VALIDATOR_FACTORY.getValidator());
    }

    @AfterAll
    static void closeValidatorFactory() {
        VALIDATOR_FACTORY.close();
    }

    @Test
    void rejectsMissingPrincipalBeforeAnyDataAccess() {
        assertError(() -> service.registerModuleClass(null, request()), ErrorCode.UNAUTHENTICATED);
        verifyNoInteractions(enrollmentRepository, peopleFacade, schedulingFacade);
    }

    @Test
    void validatesProgrammaticallyCreatedRegistrationRequestsBeforeLookingUpTheClass() {
        authenticate();
        assertError(() -> service.registerModuleClass(principal, null), ErrorCode.VALIDATION_ERROR);
        var invalidRequest = new RegisterModuleClassRequest();
        assertError(() -> service.registerModuleClass(principal, invalidRequest), ErrorCode.VALIDATION_ERROR);
        invalidRequest.setModuleClassId(0L);
        assertError(() -> service.registerModuleClass(principal, invalidRequest), ErrorCode.VALIDATION_ERROR);
        verifyNoInteractions(enrollmentRepository, peopleFacade, schedulingFacade);
    }

    @Test
    void showsNewSemesterWithoutPublishedClassesInsteadOfPreviousRegistrations() {
        authenticate();
        when(peopleFacade.findStudentByUserId(1L)).thenReturn(student);
        var upcomingSemester = semester();
        upcomingSemester.setId(8L);
        upcomingSemester.setSemesterCode("HK_2_2026_2027");
        upcomingSemester.setRegistrationStart(LocalDate.of(2026, 9, 2));
        upcomingSemester.setRegistrationEnd(LocalDate.of(2026, 9, 3));
        when(schedulingFacade.findLatestSemesterForRegistrationPage(LocalDate.of(2026, 9, 1)))
                .thenReturn(Optional.empty(), Optional.of(upcomingSemester));

        var noPeriod = service.findRegistrationPage(principal);
        assertThat(noPeriod.status()).isEqualTo(RegistrationPeriodStatus.NO_PERIOD);
        assertThat(noPeriod.semester()).isNull();
        verifyNoInteractions(curriculumCatalog, enrollmentRepository);

        when(enrollmentRepository.findAllByStudentIdOrderByRegisteredAtAscIdAsc(10L))
                .thenReturn(List.of(enrollment(EnrollmentStatus.REGISTERED, 100L, 5L, 3)));
        when(curriculumCatalog.findCurriculum(1L, 2L, TrainingType.CHINH_QUY))
                .thenReturn(Optional.of(CurriculumResponse.builder()
                        .subjects(List.of(curriculumSubject(6L, 2, SubjectType.REQUIRED)))
                        .build()));
        when(schedulingFacade.findOpenClasses(8L, Set.of(6L))).thenReturn(List.of());

        var preview = service.findRegistrationPage(principal);

        assertThat(preview.status()).isEqualTo(RegistrationPeriodStatus.PREVIEW);
        assertThat(preview.semester().semesterId()).isEqualTo(8L);
        assertThat(preview.semester().registrationStart()).isEqualTo(LocalDate.of(2026, 9, 2));
        assertThat(preview.registeredCredits()).isZero();
        assertThat(preview.minimumCredits()).isNotNull();
        assertThat(preview.maximumCredits()).isNotNull();
        assertThat(preview.neededSubjects()).isEmpty();
        assertThat(preview.advanceSubjects()).isEmpty();
        assertThat(preview.enrollments()).isEmpty();
    }

    @Test
    void keepsClosedSemesterRegistrationResultsAfterGradesAreRecorded() {
        authenticate();
        when(peopleFacade.findStudentByUserId(1L)).thenReturn(student);
        var closedSemester = semester();
        closedSemester.setRegistrationEnd(LocalDate.of(2026, 8, 31));
        when(schedulingFacade.findLatestSemesterForRegistrationPage(LocalDate.of(2026, 9, 1)))
                .thenReturn(Optional.of(closedSemester));
        var registered = enrollment(EnrollmentStatus.REGISTERED, 100L, 5L, 3);
        var completed = enrollment(EnrollmentStatus.COMPLETED, 101L, 6L, 2);
        var failed = enrollment(EnrollmentStatus.FAILED, 102L, 7L, 4);
        var dropped = enrollment(EnrollmentStatus.DROPPED, 103L, 8L, 3);
        when(enrollmentRepository.findAllByStudentIdOrderByRegisteredAtAscIdAsc(10L))
                .thenReturn(List.of(registered, completed, failed, dropped));
        when(schedulingFacade.findLecturerNamesByModuleClassIds(Set.of(100L, 101L, 102L)))
                .thenReturn(Map.of(101L, "Nguyễn Văn An"));

        var page = service.findRegistrationPage(principal);

        assertThat(page.status()).isEqualTo(RegistrationPeriodStatus.CLOSED);
        assertThat(page.semester().semesterId()).isEqualTo(7L);
        assertThat(page.registeredCredits()).isEqualTo(9);
        assertThat(page.neededSubjects()).isEmpty();
        assertThat(page.advanceSubjects()).isEmpty();
        assertThat(page.enrollments())
                .extracting(enrollment -> enrollment.moduleClassId())
                .containsExactly(100L, 101L, 102L);
        assertThat(page.enrollments().get(1).lecturerName()).isEqualTo("Nguyễn Văn An");

        var scheduleOptions = service.findRegistrationScheduleOptions(principal);
        assertThat(scheduleOptions.semesterId()).isEqualTo(7L);
        assertThat(scheduleOptions.minimumCredits()).isEqualTo(page.minimumCredits());
        assertThat(scheduleOptions.maximumCredits()).isEqualTo(page.maximumCredits());
        assertThat(scheduleOptions.neededSubjects()).isEmpty();
        assertThat(scheduleOptions.advanceSubjects()).isEmpty();
        verifyNoInteractions(curriculumCatalog, curriculumRegistration);
        verify(schedulingFacade, never()).findOpenClasses(anyLong(), anySet());
    }

    @ParameterizedTest
    @ValueSource(strings = {"HK2_2026_2027", "HK_2_2026_2027"})
    void groupsPublishedSubjectsForRegistrationPageAndScheduleOptions(String semesterCode) {
        authenticate();
        when(peopleFacade.findStudentByUserId(1L)).thenReturn(student);
        var selectedSemester = semester();
        selectedSemester.setSemesterCode(semesterCode);
        when(schedulingFacade.findLatestSemesterForRegistrationPage(LocalDate.of(2026, 9, 1)))
                .thenReturn(Optional.of(selectedSemester));
        when(curriculumCatalog.findCurriculum(1L, 2L, TrainingType.CHINH_QUY))
                .thenReturn(Optional.of(CurriculumResponse.builder()
                        .subjects(List.of(
                                curriculumSubject(5L, 2, SubjectType.REQUIRED),
                                curriculumSubject(6L, 1, SubjectType.ELECTIVE),
                                curriculumSubject(7L, 3, SubjectType.ELECTIVE),
                                curriculumSubject(8L, 4, SubjectType.REQUIRED),
                                curriculumSubject(9L, 3, SubjectType.REQUIRED),
                                curriculumSubject(10L, 1, SubjectType.REQUIRED),
                                curriculumSubject(11L, 2, SubjectType.REQUIRED)))
                        .build()));
        var registered = enrollment(EnrollmentStatus.REGISTERED, 100L, 5L, 2);
        var registeredOutsideSuggestions = enrollment(EnrollmentStatus.REGISTERED, 108L, 8L, 3);
        registeredOutsideSuggestions.setId(98L);
        var dropped = enrollment(EnrollmentStatus.DROPPED, 101L, 10L, 3);
        var passed = enrollment(EnrollmentStatus.COMPLETED, 90L, 11L, 3);
        var failed = enrollment(EnrollmentStatus.FAILED, 91L, 6L, 3);
        when(enrollmentRepository.findAllByStudentIdOrderByRegisteredAtAscIdAsc(10L))
                .thenReturn(List.of(registered, dropped, passed, failed, registeredOutsideSuggestions));
        var scheduledClass = moduleClass();
        scheduledClass.setCurrentSize(40);
        var scheduledClasses = List.of(
                scheduledClass,
                registrationClass(106L, 6L),
                registrationClass(107L, 7L),
                registrationClass(109L, 9L),
                registrationClass(110L, 10L));
        when(schedulingFacade.findOpenClasses(7L, Set.of(5L, 6L, 7L, 9L, 10L))).thenReturn(scheduledClasses);
        var blockedAdvance = registrationSubject(9L);
        blockedAdvance.setPrerequisites(
                List.of(SubjectSimpleResponse.builder().id(99L).build()));
        when(curriculumRegistration.requireRegistrationSubjects(Set.of(5L, 6L, 7L, 9L, 10L)))
                .thenReturn(List.of(
                        subject(),
                        registrationSubject(6L),
                        registrationSubject(7L),
                        blockedAdvance,
                        registrationSubject(10L)));
        when(schedulingFacade.findLecturerNamesByModuleClassIds(Set.of(100L, 108L)))
                .thenReturn(Map.of(100L, "Nguyễn Văn An", 108L, "Trần Thị Bình"));

        var page = service.findRegistrationPage(principal);

        assertThat(page.status()).isEqualTo(RegistrationPeriodStatus.OPEN);
        assertThat(page.neededSubjects())
                .extracting(RegistrationSubjectResponse::subjectId)
                .containsExactly(5L, 6L, 10L);
        assertThat(page.advanceSubjects())
                .extracting(RegistrationSubjectResponse::subjectId)
                .containsExactly(7L);
        assertThat(page.neededSubjects().getFirst().classes()).singleElement().satisfies(moduleClass -> {
            assertThat(moduleClass.remainingSeats()).isZero();
            assertThat(moduleClass.enrollmentId()).isEqualTo(90L);
        });
        assertThat(page.registeredCredits()).isEqualTo(5);
        assertThat(page.enrollments())
                .satisfiesExactly(
                        enrollment -> {
                            assertThat(enrollment.enrollmentId()).isEqualTo(90L);
                            assertThat(enrollment.lecturerName()).isEqualTo("Nguyễn Văn An");
                        },
                        enrollment -> {
                            assertThat(enrollment.enrollmentId()).isEqualTo(98L);
                            assertThat(enrollment.lecturerName()).isEqualTo("Trần Thị Bình");
                        });

        var scheduleOptions = service.findRegistrationScheduleOptions(principal);

        assertThat(scheduleOptions.semesterId()).isEqualTo(7L);
        assertThat(scheduleOptions.neededSubjects())
                .extracting(ScheduleOptionSubjectResponse::subjectId)
                .containsExactly(5L, 6L, 10L);
        assertThat(scheduleOptions.advanceSubjects())
                .extracting(ScheduleOptionSubjectResponse::subjectId)
                .containsExactly(7L);
        assertThat(scheduleOptions.neededSubjects().getFirst().classes())
                .singleElement()
                .satisfies(moduleClass -> {
                    assertThat(moduleClass.moduleClassId()).isEqualTo(100L);
                    assertThat(moduleClass.remainingSeats()).isZero();
                    assertThat(moduleClass.schedules()).containsExactlyElementsOf(scheduledClass.getSchedules());
                });
        verify(schedulingFacade, never()).reserveSeat(anyLong());
    }

    @Test
    void rejectsDirectRegistrationBeyondTheNextProgramSemester() {
        prepareRegistrationBeforeSubjectRules(List.of(), 3);

        assertError(
                () -> service.registerModuleClass(principal, request()),
                ErrorCode.ENROLLMENT_SUBJECT_OUTSIDE_REGISTRATION_PLAN);

        verifyNoInteractions(curriculumRegistration);
        verify(schedulingFacade, never()).reserveSeat(anyLong());
    }

    @Test
    void registersWithCurrentCreditsAndWarnsBelowMinimumOnVietnamClosingDay() {
        prepareRegistration(List.of());
        when(enrollmentRepository.saveAndFlush(any())).thenAnswer(invocation -> {
            Enrollment enrollment = invocation.getArgument(0);
            enrollment.setId(90L);
            return enrollment;
        });
        var response = service.registerModuleClass(principal, request());
        assertThat(response.registeredCredits()).isEqualTo(3);
        assertThat(response.warnings()).hasSize(1);
        assertThat(response.enrollment().getStatus()).isEqualTo("REGISTERED");
        assertThat(response.enrollment().getCredits()).isEqualTo(3);
        assertThat(response.enrollment().getRegisteredAt()).isEqualTo(LocalDateTime.parse("2026-09-01T00:30:00"));
        var savedEnrollment = ArgumentCaptor.forClass(Enrollment.class);
        verify(enrollmentRepository).saveAndFlush(savedEnrollment.capture());
        assertThat(savedEnrollment.getValue().getCreatedAt()).isEqualTo(LocalDateTime.parse("2026-08-31T17:30:00"));
        assertThat(savedEnrollment.getValue().getUpdatedAt()).isEqualTo(LocalDateTime.parse("2026-08-31T17:30:00"));
        var order = inOrder(schedulingFacade, peopleFacade, enrollmentRepository);
        order.verify(schedulingFacade).findSemesterIdByModuleClassId(100L);
        order.verify(schedulingFacade).lockSemester(7L);
        order.verify(peopleFacade).lockStudentByUserId(1L);
        order.verify(schedulingFacade).lockModuleClass(100L);
        order.verify(enrollmentRepository).findAllByStudentIdOrderByRegisteredAtAscIdAsc(10L);
        order.verify(schedulingFacade).findScheduleConflicts(100L, Set.of());
        order.verify(schedulingFacade).reserveSeat(100L);
        order.verify(enrollmentRepository).saveAndFlush(any());
    }

    @Test
    void repeatedRegistrationDoesNotReserveOrInsertTwice() {
        authenticate();
        when(schedulingFacade.findSemesterIdByModuleClassId(100L)).thenReturn(7L);
        when(schedulingFacade.lockSemester(7L)).thenReturn(semester());
        when(peopleFacade.lockStudentByUserId(1L)).thenReturn(student);
        when(schedulingFacade.lockModuleClass(100L)).thenReturn(moduleClass());
        var existing = enrollment(EnrollmentStatus.REGISTERED, 100L, 5L, 3);
        when(enrollmentRepository.findAllByStudentIdOrderByRegisteredAtAscIdAsc(10L))
                .thenReturn(List.of(existing));
        assertThat(service.registerModuleClass(principal, request()).registeredCredits())
                .isEqualTo(3);
        verify(schedulingFacade, never()).reserveSeat(anyLong());
        verify(enrollmentRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsAnotherClassOfTheSameSubject() {
        prepareRegistrationBeforeSubjectRules(List.of(enrollment(EnrollmentStatus.REGISTERED, 101L, 5L, 3)));
        assertError(() -> service.registerModuleClass(principal, request()), ErrorCode.ALREADY_ENROLLED);
        verify(schedulingFacade, never()).reserveSeat(anyLong());
    }

    @Test
    void rejectsPreviouslyPassedSubjectAndKeepsHistory() {
        prepareRegistrationBeforeSubjectRules(List.of(enrollment(EnrollmentStatus.COMPLETED, 90L, 5L, 2)));
        assertError(() -> service.registerModuleClass(principal, request()), ErrorCode.ENROLLMENT_SUBJECT_COMPLETED);
        verify(enrollmentRepository, never()).saveAndFlush(any());
    }

    @Test
    void retakeUsesThreeCreditsRatherThanTwoFromFailedAttempt() {
        prepareRegistration(List.of(enrollment(EnrollmentStatus.FAILED, 90L, 5L, 2)));
        when(enrollmentRepository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        assertThat(service.registerModuleClass(principal, request())
                        .enrollment()
                        .getCredits())
                .isEqualTo(3);
    }

    @Test
    void reportsMissingPrerequisitesWithoutWriting() {
        prepareRegistrationBeforeSubjectRules(List.of());
        var subject = subject();
        subject.setPrerequisites(List.of(SubjectSimpleResponse.builder()
                .id(4L)
                .subjectCode("CS4")
                .subjectName("Môn trước")
                .build()));
        when(curriculumRegistration.requireRegistrationSubjects(Set.of(5L))).thenReturn(List.of(subject));
        assertThatThrownBy(() -> service.registerModuleClass(principal, request()))
                .isInstanceOfSatisfying(EnrollmentException.class, exception -> {
                    assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.PREREQUISITE_NOT_MET);
                    assertThat(exception.getErrors()).singleElement().satisfies(error -> assertThat(error.getMessage())
                            .contains("CS4"));
                });
        verify(schedulingFacade, never()).reserveSeat(anyLong());
    }

    @Test
    void readsChangedCreditLimitsOnNextRegistrationAndReturnsTheSameLimitsUsedForValidation() {
        prepareRegistration(List.of(enrollment(EnrollmentStatus.REGISTERED, 101L, 6L, 18)));
        when(systemConfigService.getSnapshot())
                .thenReturn(SystemConfigTestData.snapshot(Map.of(
                        SystemConfigKey.ENROLLMENT_MINIMUM_CREDITS, "0",
                        SystemConfigKey.ENROLLMENT_MAXIMUM_CREDITS, "20")));
        assertError(
                () -> service.registerModuleClass(principal, request()), ErrorCode.ENROLLMENT_CREDIT_LIMIT_EXCEEDED);
        verify(schedulingFacade, never()).reserveSeat(anyLong());
        when(systemConfigService.getSnapshot())
                .thenReturn(SystemConfigTestData.snapshot(Map.of(
                        SystemConfigKey.ENROLLMENT_MINIMUM_CREDITS, "0",
                        SystemConfigKey.ENROLLMENT_MAXIMUM_CREDITS, "22")));
        when(enrollmentRepository.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var response = service.registerModuleClass(principal, request());
        assertThat(response.registeredCredits()).isEqualTo(21);
        assertThat(response.maximumCredits()).isEqualTo(22);
        assertThat(response.minimumCredits()).isZero();
        assertThat(response.warnings()).isEmpty();
    }

    @Test
    void rejectsFullClass() {
        prepareRegistration(List.of());
        var moduleClass = moduleClass();
        moduleClass.setCurrentSize(40);
        when(schedulingFacade.lockModuleClass(100L)).thenReturn(moduleClass);
        assertError(() -> service.registerModuleClass(principal, request()), ErrorCode.CAPACITY_FULL);
        verify(schedulingFacade, never()).reserveSeat(anyLong());
    }

    @Test
    void rejectsRegistrationAfterClosingDayBeforeStudentLock() {
        authenticate();
        when(schedulingFacade.findSemesterIdByModuleClassId(100L)).thenReturn(7L);
        var semester = semester();
        semester.setRegistrationEnd(LocalDate.of(2026, 8, 31));
        when(schedulingFacade.lockSemester(7L)).thenReturn(semester);
        assertError(() -> service.registerModuleClass(principal, request()), ErrorCode.REGISTRATION_CLOSED);
        verifyNoInteractions(peopleFacade, enrollmentRepository);
    }

    @Test
    void dropsOwnedEnrollmentOnceAndPreservesRecord() {
        prepareDrop();
        var enrollment = enrollment(EnrollmentStatus.REGISTERED, 100L, 5L, 3);
        when(enrollmentRepository.findByIdAndStudentIdAndDeletedFalse(90L, 10L)).thenReturn(Optional.of(enrollment));
        when(schedulingFacade.lockModuleClass(100L)).thenReturn(moduleClass());
        when(enrollmentRepository.findAllByStudentIdOrderByRegisteredAtAscIdAsc(10L))
                .thenReturn(List.of(enrollment));
        var response = service.dropEnrollment(principal, 90L);
        assertThat(response.enrollment().getStatus()).isEqualTo("DROPPED");
        assertThat(response.enrollment().getDroppedAt()).isEqualTo(LocalDateTime.parse("2026-09-01T00:30:00"));
        assertThat(enrollment.getUpdatedAt()).isEqualTo(LocalDateTime.parse("2026-08-31T17:30:00"));
        assertThat(response.registeredCredits()).isZero();
        verify(schedulingFacade).releaseSeat(100L);
        service.dropEnrollment(principal, 90L);
        verify(schedulingFacade, times(1)).releaseSeat(100L);
        verify(enrollmentRepository, never()).delete(any(Enrollment.class));
    }

    @Test
    void cannotDropEnrollmentBelongingToAnotherStudent() {
        authenticate();
        when(peopleFacade.findStudentByUserId(1L)).thenReturn(student);
        assertError(() -> service.dropEnrollment(principal, 90L), ErrorCode.ENROLLMENT_NOT_FOUND);
        verifyNoInteractions(schedulingFacade);
        verify(peopleFacade, never()).lockStudentByUserId(anyLong());
    }

    private void prepareDrop() {
        authenticate();
        when(peopleFacade.findStudentByUserId(1L)).thenReturn(student);
        when(enrollmentRepository.findSemesterIdByIdAndStudentId(90L, 10L)).thenReturn(Optional.of(7L));
        when(schedulingFacade.lockSemester(7L)).thenReturn(semester());
        when(peopleFacade.lockStudentByUserId(1L)).thenReturn(student);
    }

    private void prepareRegistration(List<Enrollment> history) {
        prepareRegistrationBeforeSubjectRules(history);
        when(curriculumRegistration.requireRegistrationSubjects(Set.of(5L))).thenReturn(List.of(subject()));
    }

    private void prepareRegistrationBeforeSubjectRules(List<Enrollment> history) {
        prepareRegistrationBeforeSubjectRules(history, 1);
    }

    private void prepareRegistrationBeforeSubjectRules(List<Enrollment> history, int recommendedSemester) {
        authenticate();
        when(schedulingFacade.findSemesterIdByModuleClassId(100L)).thenReturn(7L);
        when(schedulingFacade.lockSemester(7L)).thenReturn(semester());
        when(peopleFacade.lockStudentByUserId(1L)).thenReturn(student);
        when(schedulingFacade.lockModuleClass(100L)).thenReturn(moduleClass());
        when(enrollmentRepository.findAllByStudentIdOrderByRegisteredAtAscIdAsc(10L))
                .thenReturn(history);
        when(curriculumCatalog.findCurriculum(1L, 2L, TrainingType.CHINH_QUY))
                .thenReturn(Optional.of(CurriculumResponse.builder()
                        .subjects(List.of(curriculumSubject(5L, recommendedSemester, SubjectType.REQUIRED)))
                        .build()));
    }

    private void authenticate() {
        when(identityFacade.requireCurrentUser(principal))
                .thenReturn(UserInfoResponse.builder().id(1L).build());
    }

    private RegisterModuleClassRequest request() {
        var request = new RegisterModuleClassRequest();
        request.setModuleClassId(100L);
        return request;
    }

    private SemesterResponse semester() {
        return SemesterResponse.builder()
                .id(7L)
                .semesterCode("HK_1_2026_2027")
                .registrationStart(LocalDate.of(2026, 8, 20))
                .registrationEnd(LocalDate.of(2026, 9, 1))
                .isLocked(false)
                .build();
    }

    private ModuleClassResponse moduleClass() {
        return ModuleClassResponse.builder()
                .id(100L)
                .semesterId(7L)
                .subjectId(5L)
                .moduleClassCode("MC100")
                .lecturerId(8L)
                .maxCapacity(40)
                .currentSize(0)
                .status(ModuleClassStatus.OPEN)
                .schedules(List.of(ClassScheduleResponse.builder().id(1L).build()))
                .build();
    }

    private SubjectResponse subject() {
        return registrationSubject(5L);
    }

    private SubjectResponse registrationSubject(Long subjectId) {
        return SubjectResponse.builder()
                .id(subjectId)
                .subjectCode("CS" + subjectId)
                .subjectName("Môn mới")
                .credits(3)
                .prerequisites(List.of())
                .build();
    }

    private CurriculumSubjectResponse curriculumSubject(
            Long subjectId, int recommendedSemester, SubjectType subjectType) {
        return CurriculumSubjectResponse.builder()
                .subjectId(subjectId)
                .recommendSemester(recommendedSemester)
                .subjectType(subjectType)
                .build();
    }

    private ModuleClassResponse registrationClass(Long moduleClassId, Long subjectId) {
        var moduleClass = moduleClass();
        moduleClass.setId(moduleClassId);
        moduleClass.setSubjectId(subjectId);
        return moduleClass;
    }

    private Enrollment enrollment(EnrollmentStatus status, Long classId, Long subjectId, int credits) {
        var enrollment = Enrollment.builder()
                .studentId(10L)
                .moduleClassId(classId)
                .subjectId(subjectId)
                .semesterId(7L)
                .credits(credits)
                .status(status)
                .build();
        enrollment.setId(90L);
        return enrollment;
    }

    private void assertError(org.assertj.core.api.ThrowableAssert.ThrowingCallable action, ErrorCode error) {
        assertThatThrownBy(action)
                .isInstanceOfSatisfying(EnrollmentException.class, exception -> assertThat(exception.getErrorCode())
                        .isEqualTo(error));
    }
}
