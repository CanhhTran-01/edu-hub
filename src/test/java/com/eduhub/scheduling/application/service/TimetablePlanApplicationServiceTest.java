package com.eduhub.scheduling.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.eduhub.curriculum.application.facade.CurriculumFacade;
import com.eduhub.curriculum.domain.model.Subject;
import com.eduhub.identity.application.facade.IdentityFacade;
import com.eduhub.people.application.facade.PeopleFacade;
import com.eduhub.scheduling.TimetableTestData;
import com.eduhub.scheduling.api.dto.request.*;
import com.eduhub.scheduling.api.dto.request.ApplyTimetablePlanRequest;
import com.eduhub.scheduling.api.dto.request.CreateTimetablePlanRequest;
import com.eduhub.scheduling.api.dto.response.OpeningSubjectResponse;
import com.eduhub.scheduling.application.exception.TimetableException;
import com.eduhub.scheduling.application.validation.SchedulingRequestValidator;
import com.eduhub.scheduling.domain.enums.*;
import com.eduhub.scheduling.domain.enums.ModuleClassStatus;
import com.eduhub.scheduling.domain.enums.RoomStatus;
import com.eduhub.scheduling.domain.enums.TimetablePlanState;
import com.eduhub.scheduling.domain.model.*;
import com.eduhub.scheduling.domain.repository.*;
import com.eduhub.scheduling.infrastructure.config.TimetablingSettings;
import com.eduhub.scheduling.infrastructure.persistence.TimetablePlanCodec;
import com.eduhub.shared.exception.ErrorCode;
import jakarta.persistence.EntityManager;
import jakarta.validation.Validation;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.oauth2.jwt.Jwt;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
class TimetablePlanApplicationServiceTest {
    @Mock
    private SemesterRepository semesterRepository;

    @Mock
    private ModuleClassRepository moduleClassRepository;

    @Mock
    private ClassScheduleRepository scheduleRepository;

    @Mock
    private RoomRepository roomRepository;

    @Mock
    private TimetablePlanRepository planRepository;

    @Mock
    private TimetableSnapshotService snapshotService;

    @Mock
    private TimetablePlanExecutionService executionService;

    @Mock
    private ModuleClassApplicationService moduleClassService;

    @Mock
    private PeopleFacade.Scheduling peopleFacade;

    @Mock
    private CurriculumFacade.ClassOpening curriculumFacade;

    @Mock
    private IdentityFacade identityFacade;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Mock
    private EntityManager entityManager;

    @Spy
    private TimetablingSettings settings = new TimetablingSettings();

    @Spy
    private TimetablePlanCodec codec =
            new TimetablePlanCodec(JsonMapper.builder().build());

    @Spy
    private Clock clock = Clock.fixed(Instant.parse("2026-11-12T00:00:00Z"), ZoneId.of("Asia/Ho_Chi_Minh"));

    @Spy
    private SchedulingRequestValidator requestValidator = new SchedulingRequestValidator(
            Validation.buildDefaultValidatorFactory().getValidator());

    @InjectMocks
    private TimetablePlanApplicationService service;

    private final Jwt principal =
            Jwt.withTokenValue("token").header("alg", "HS256").subject("admin").build();
    private final TimetableProblem problem = TimetableTestData.problem(1, 1, 6);

    @Test
    void rejectsDirectUnauthenticatedCallsBeforeAccessingData() {
        assertError(() -> service.createPlan(null, 7L, new CreateTimetablePlanRequest()), ErrorCode.UNAUTHENTICATED);
        assertError(() -> service.findPlan(null, 9L), ErrorCode.UNAUTHENTICATED);
        assertError(() -> service.applyPlan(null, 9L, new ApplyTimetablePlanRequest(0L)), ErrorCode.UNAUTHENTICATED);
        verifyNoInteractions(semesterRepository, planRepository, snapshotService);
    }

    @Test
    void rejectsMalformedAdditionalSubjectsFromDirectCallBeforePreparingClassesOrQueuingSolver() {
        var semester = semester();
        when(semesterRepository.findForUpdateByIdAndDeletedFalse(7L)).thenReturn(Optional.of(semester));
        var request = new CreateTimetablePlanRequest();
        request.setAdditionalSubjects(List.of(new CreateTimetablePlanRequest.AdditionalSubject(1L, 0)));

        assertError(() -> service.createPlan(principal, 7L, request), ErrorCode.VALIDATION_ERROR);
        verify(planRepository, never()).saveAndFlush(any());
        verifyNoInteractions(moduleClassService, snapshotService, eventPublisher);
    }

    @Test
    void createsDurableDraftAndPublishesWorkOnlyAfterSaving() {
        var semester = semester();
        when(semesterRepository.findForUpdateByIdAndDeletedFalse(7L)).thenReturn(Optional.of(semester));
        when(moduleClassRepository.findAllBySemester_IdOrderByIdAsc(7L)).thenReturn(List.of(moduleClass(semester)));
        when(snapshotService.loadSchedulingProblem(eq(semester), anyList())).thenReturn(problem);
        when(planRepository.saveAndFlush(any())).thenAnswer(invocation -> {
            TimetablePlan plan = invocation.getArgument(0);
            plan.setId(9L);
            return plan;
        });
        var response = service.createPlan(principal, 7L, new CreateTimetablePlanRequest());
        assertThat(response.state()).isEqualTo(TimetablePlanState.QUEUED);
        assertThat(response.canApply()).isFalse();
        var savedPlan = ArgumentCaptor.forClass(TimetablePlan.class);
        verify(planRepository).saveAndFlush(savedPlan.capture());
        assertThat(savedPlan.getValue().getExpiresAt())
                .isEqualTo(
                        LocalDateTime.parse("2026-11-12T07:00:00").plusSeconds(settings.getSpentLimitSeconds() + 120));
        assertThat(savedPlan.getValue().getCreatedAt()).isEqualTo(LocalDateTime.parse("2026-11-12T00:00:00"));
        var ordering = inOrder(planRepository, eventPublisher);
        ordering.verify(planRepository).existsByStateInAndDeletedFalse(any());
        ordering.verify(planRepository).saveAndFlush(any());
        ordering.verify(eventPublisher).publishEvent(new TimetablePlanApplicationService.PlanCreated(9L));
        verifyNoInteractions(scheduleRepository, entityManager);
    }

    @Test
    void stagesSuggestedShortfallAndCreatesRealClassOnlyOnceOnApply() {
        var semester = semester();
        var requirement = problem.classes().getFirst();
        var draftProblem = new TimetableProblem(
                problem.semesterId(),
                problem.startDate(),
                problem.endDate(),
                problem.registrationStart(),
                problem.registrationEnd(),
                List.of(requirement.withModuleClassId(-1L)),
                problem.lecturers(),
                problem.rooms(),
                List.of(),
                List.of(),
                Set.of(),
                null);
        var planningClass = moduleClass(semester, null, requirement.moduleClassCode());
        var applyingClass = moduleClass(semester, null, requirement.moduleClassCode());
        when(semesterRepository.findForUpdateByIdAndDeletedFalse(7L)).thenReturn(Optional.of(semester));
        when(moduleClassService.findSubjectsToOpen(7L))
                .thenReturn(List.of(OpeningSubjectResponse.builder()
                        .subjectId(1L)
                        .recommendedClassCount(2)
                        .existingClassCount(1)
                        .build()));
        when(moduleClassService.prepareTimetableClasses(eq(semester), any(), eq(List.of()), eq(Set.of())))
                .thenReturn(List.of(planningClass));
        when(moduleClassService.prepareTimetableClasses(
                        eq(semester), any(), eq(List.of()), eq(Set.of(requirement.moduleClassCode()))))
                .thenReturn(List.of(applyingClass));
        when(snapshotService.loadSchedulingProblem(eq(semester), anyList())).thenReturn(draftProblem);
        when(planRepository.saveAndFlush(any(TimetablePlan.class))).thenAnswer(invocation -> {
            TimetablePlan plan = invocation.getArgument(0);
            plan.setId(9L);
            return plan;
        });

        var queued = service.createPlan(principal, 7L, new CreateTimetablePlanRequest());
        assertThat(queued.draftModuleClasses()).singleElement().satisfies(draft -> {
            assertThat(draft.draftClassId()).isEqualTo(1L);
            assertThat(draft.subjectId()).isEqualTo(1L);
        });
        var createBatch = ArgumentCaptor.forClass(CreateModuleClassesRequest.class);
        verify(moduleClassService)
                .prepareTimetableClasses(eq(semester), createBatch.capture(), eq(List.of()), eq(Set.of()));
        assertThat(createBatch.getValue().getSubjects())
                .singleElement()
                .satisfies(subject -> assertThat(subject.getClasses()).hasSize(1));
        assertThat(queued.moduleClassIdsToSchedule()).isEmpty();
        verify(moduleClassRepository, never()).saveAllAndFlush(any());
        verifyNoInteractions(scheduleRepository);
        var stagedPlan = ArgumentCaptor.forClass(TimetablePlan.class);
        verify(planRepository).saveAndFlush(stagedPlan.capture());
        var plan = stagedPlan.getValue();
        plan.setState(TimetablePlanState.FEASIBLE);
        plan.setHardPenalty(0L);
        plan.setAllocationJson(codec.write(TimetableTestData.allocation(draftProblem)));
        when(planRepository.findSemesterIdById(9L)).thenReturn(Optional.of(7L));
        when(planRepository.findForUpdateById(9L)).thenReturn(Optional.of(plan));
        when(planRepository.findByIdAndDeletedFalse(9L)).thenReturn(Optional.of(plan));
        when(roomRepository.findForUpdateByIdAndDeletedFalse(501L)).thenReturn(Optional.of(activeRoom()));
        when(moduleClassRepository.saveAllAndFlush(List.of(applyingClass))).thenAnswer(invocation -> {
            assertThat(applyingClass.getId()).isNull();
            applyingClass.setId(300L);
            return List.of(applyingClass);
        });

        var preview = service.findPlan(principal, 9L);
        assertThat(preview.allocation().sessions()).allSatisfy(session -> {
            assertThat(session.moduleClassId()).isNull();
            assertThat(session.draftClassId()).isEqualTo(1L);
        });
        var applied = service.applyPlan(principal, 9L, new ApplyTimetablePlanRequest(0L));
        assertThat(applied.state()).isEqualTo(TimetablePlanState.APPLIED);
        assertThat(applied.moduleClassIdsToSchedule()).containsExactly(300L);
        assertThat(applied.draftModuleClasses()).isEmpty();
        assertThat(applied.allocation().sessions()).allSatisfy(session -> {
            assertThat(session.moduleClassId()).isEqualTo(300L);
            assertThat(session.draftClassId()).isNull();
        });
        assertThat(applyingClass.getStatus()).isEqualTo(ModuleClassStatus.SCHEDULED);
        assertThat(service.applyPlan(principal, 9L, new ApplyTimetablePlanRequest(0L))
                        .moduleClassIdsToSchedule())
                .containsExactly(300L);
        verify(moduleClassRepository).saveAllAndFlush(List.of(applyingClass));
        verify(scheduleRepository).saveAllAndFlush(any());
        verify(moduleClassService).findSubjectsToOpen(7L);
    }

    @Test
    void blocksSolvingOnceRegistrationStartsEvenWithZeroStudents() {
        var semester = semester();
        semester.setRegistrationStart(LocalDate.now(clock));
        when(semesterRepository.findForUpdateByIdAndDeletedFalse(7L)).thenReturn(Optional.of(semester));
        when(moduleClassRepository.findAllBySemester_IdOrderByIdAsc(7L)).thenReturn(List.of(moduleClass(semester)));
        assertError(
                () -> service.createPlan(principal, 7L, new CreateTimetablePlanRequest()),
                ErrorCode.TIMETABLE_REGISTRATION_STARTED);
        var plan = plan();
        when(planRepository.findSemesterIdById(9L)).thenReturn(Optional.of(7L));
        when(planRepository.findForUpdateById(9L)).thenReturn(Optional.of(plan));
        assertError(
                () -> service.applyPlan(principal, 9L, new ApplyTimetablePlanRequest(0L)),
                ErrorCode.TIMETABLE_REGISTRATION_STARTED);
        verifyNoInteractions(snapshotService, eventPublisher);
    }

    @Test
    void rejectsOldRevisionBeforeWritingAnything() {
        var plan = plan();
        preparePlanLookup(plan);
        assertError(
                () -> service.applyPlan(principal, 9L, new ApplyTimetablePlanRequest(3L)),
                ErrorCode.TIMETABLE_STALE_PLAN);
        verifyNoInteractions(snapshotService, roomRepository, scheduleRepository, entityManager);
    }

    @Test
    void refusesStaleInputsAndKeepsClassAndOfficialSchedulesUnchanged() {
        var plan = plan();
        var moduleClass = prepareApplying(plan);
        plan.setInputFingerprint("changed");
        assertError(
                () -> service.applyPlan(principal, 9L, new ApplyTimetablePlanRequest(0L)),
                ErrorCode.TIMETABLE_STALE_PLAN);
        assertThat(moduleClass.getStatus()).isEqualTo(ModuleClassStatus.UNSCHEDULED);
        assertThat(moduleClass.getLecturerId()).isNull();
        verifyNoInteractions(scheduleRepository);
    }

    @Test
    void appliesOnlyNewClassesAndKeepsEarlyOpenedClassesUntouched() {
        var plan = plan();
        var previousAllocation = TimetableTestData.allocation(problem);
        var expandedProblem = TimetableTestData.problem(1, 2, 6);
        var oldRequirement = new TimetableProblem.ClassRequirement(
                100L, "MC_1_0", 1L, "CS1", 6, 60, 0, ModuleClassStatus.OPEN, 201L);
        var incrementalProblem = new TimetableProblem(
                expandedProblem.semesterId(),
                expandedProblem.startDate(),
                expandedProblem.endDate(),
                expandedProblem.registrationStart(),
                expandedProblem.registrationEnd(),
                List.of(oldRequirement, expandedProblem.classes().getLast()),
                expandedProblem.lecturers(),
                expandedProblem.rooms(),
                List.of(),
                List.of(),
                Set.of(100L),
                previousAllocation);
        plan.setProblemJson(codec.write(incrementalProblem));
        plan.setInputFingerprint(codec.fingerprint(incrementalProblem));
        plan.setAllocationJson(codec.write(TimetableTestData.allocation(incrementalProblem)));
        var semester = preparePlanLookup(plan);
        var openedClass = moduleClass(semester);
        openedClass.applyTeachingAssignment(201L);
        openedClass.openRegistration();
        var newClass = moduleClass(semester, 101L, "MC_1_1");
        var semesterClasses = List.of(openedClass, newClass);
        when(moduleClassRepository.findAllBySemester_IdOrderByIdAsc(7L)).thenReturn(semesterClasses);
        when(moduleClassRepository.findForUpdateByIdAndDeletedFalse(100L)).thenReturn(Optional.of(openedClass));
        when(moduleClassRepository.findForUpdateByIdAndDeletedFalse(101L)).thenReturn(Optional.of(newClass));
        when(snapshotService.loadSchedulingProblem(semester, semesterClasses)).thenReturn(incrementalProblem);
        when(roomRepository.findForUpdateByIdAndDeletedFalse(501L)).thenReturn(Optional.of(activeRoom()));

        var response = service.applyPlan(principal, 9L, new ApplyTimetablePlanRequest(0L));
        assertThat(response.state()).isEqualTo(TimetablePlanState.APPLIED);
        assertThat(response.moduleClassIdsToSchedule()).containsExactly(101L);
        assertThat(openedClass.getStatus()).isEqualTo(ModuleClassStatus.OPEN);
        assertThat(openedClass.getLecturerId()).isEqualTo(201L);
        assertThat(openedClass.getUpdatedAt()).isNull();
        assertThat(newClass.getStatus()).isEqualTo(ModuleClassStatus.SCHEDULED);
        assertThat(newClass.getLecturerId()).isEqualTo(201L);
        verify(moduleClassRepository).saveAll(List.of(newClass));
        assertThat(plan.getAppliedAt()).isEqualTo(LocalDateTime.parse("2026-11-12T07:00:00"));
        assertThat(plan.getUpdatedAt()).isEqualTo(LocalDateTime.parse("2026-11-12T00:00:00"));
        var schedules = ArgumentCaptor.forClass(List.class);
        verify(scheduleRepository).saveAllAndFlush(schedules.capture());
        assertThat((List<ClassSchedule>) schedules.getValue()).hasSize(2).allSatisfy(schedule -> {
            assertThat(schedule.getModuleClass()).isSameAs(newClass);
            assertThat(schedule.getStartDate()).isEqualTo(schedule.getEndDate());
            assertThat(schedule.getLessonOrderEnd() - schedule.getLessonOrderStart() + 1)
                    .isEqualTo(3);
        });
        var ordering = inOrder(peopleFacade, curriculumFacade, roomRepository, snapshotService, scheduleRepository);
        ordering.verify(peopleFacade).lockLecturersForTimetabling(Set.of(201L));
        ordering.verify(curriculumFacade).requireOpenableSubjects(Set.of(1L));
        ordering.verify(roomRepository).findForUpdateByIdAndDeletedFalse(501L);
        ordering.verify(snapshotService).loadSchedulingProblem(semester, semesterClasses);
        ordering.verify(scheduleRepository).saveAllAndFlush(any());
        verifyNoMoreInteractions(scheduleRepository);
    }

    @Test
    void treatsRepeatedApplyAsReadWithoutReplacingSchedulesAgain() {
        var plan = plan();
        plan.setState(TimetablePlanState.APPLIED);
        plan.setAppliedAt(LocalDateTime.now(clock));
        preparePlanLookup(plan);
        assertThat(service.applyPlan(principal, 9L, new ApplyTimetablePlanRequest(0L))
                        .state())
                .isEqualTo(TimetablePlanState.APPLIED);
        verifyNoInteractions(snapshotService, roomRepository, scheduleRepository, entityManager);
    }

    private ModuleClass prepareApplying(TimetablePlan plan) {
        var semester = preparePlanLookup(plan);
        var moduleClass = moduleClass(semester);
        when(moduleClassRepository.findAllBySemester_IdOrderByIdAsc(7L)).thenReturn(List.of(moduleClass));
        when(moduleClassRepository.findForUpdateByIdAndDeletedFalse(100L)).thenReturn(Optional.of(moduleClass));
        when(snapshotService.loadSchedulingProblem(eq(semester), anyList())).thenReturn(problem);
        when(roomRepository.findForUpdateByIdAndDeletedFalse(501L)).thenReturn(Optional.of(activeRoom()));
        return moduleClass;
    }

    private Room activeRoom() {
        var room = Room.builder()
                .roomCode("101-TA1")
                .capacity(80)
                .status(RoomStatus.ACTIVE)
                .build();
        room.setId(501L);
        return room;
    }

    private Semester preparePlanLookup(TimetablePlan plan) {
        var semester = semester();
        when(planRepository.findSemesterIdById(9L)).thenReturn(Optional.of(7L));
        when(semesterRepository.findForUpdateByIdAndDeletedFalse(7L)).thenReturn(Optional.of(semester));
        when(planRepository.findForUpdateById(9L)).thenReturn(Optional.of(plan));
        return semester;
    }

    private TimetablePlan plan() {
        var plan = TimetablePlan.builder()
                .semesterId(7L)
                .state(TimetablePlanState.FEASIBLE)
                .hardPenalty(0L)
                .softPenalty(0L)
                .problemJson(codec.write(problem))
                .inputFingerprint(codec.fingerprint(problem))
                .allocationJson(codec.write(TimetableTestData.allocation(problem)))
                .diagnosticsJson("[]")
                .build();
        plan.setId(9L);
        return plan;
    }

    private Semester semester() {
        var semester = Semester.builder()
                .semesterCode("HK_1_2027_2028")
                .startDate(problem.startDate())
                .endDate(problem.endDate())
                .registrationStart(problem.registrationStart())
                .registrationEnd(problem.registrationEnd())
                .build();
        semester.setId(7L);
        return semester;
    }

    private ModuleClass moduleClass(Semester semester) {
        return moduleClass(semester, 100L, "MC_1_0");
    }

    private ModuleClass moduleClass(Semester semester, Long classId, String classCode) {
        var subject =
                Subject.builder().subjectCode("CS1").totalTeachingPeriods(6).build();
        subject.setId(1L);
        var moduleClass = ModuleClass.builder()
                .moduleClassCode(classCode)
                .subjectId(subject.getId())
                .semester(semester)
                .maxCapacity(60)
                .status(ModuleClassStatus.UNSCHEDULED)
                .build();
        moduleClass.setId(classId);
        return moduleClass;
    }

    private void assertError(org.assertj.core.api.ThrowableAssert.ThrowingCallable action, ErrorCode expected) {
        assertThatThrownBy(action)
                .isInstanceOfSatisfying(TimetableException.class, exception -> assertThat(exception.getErrorCode())
                        .isEqualTo(expected));
    }
}
