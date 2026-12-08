package com.eduhub.scheduling.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.eduhub.curriculum.api.dto.response.SubjectSimpleResponse;
import com.eduhub.curriculum.application.facade.CurriculumFacade;
import com.eduhub.curriculum.domain.model.Subject;
import com.eduhub.people.api.dto.response.TimetableLecturerResponse;
import com.eduhub.people.application.facade.PeopleFacade;
import com.eduhub.scheduling.TimetableTestData;
import com.eduhub.scheduling.application.exception.TimetableException;
import com.eduhub.scheduling.domain.enums.*;
import com.eduhub.scheduling.domain.enums.ModuleClassStatus;
import com.eduhub.scheduling.domain.enums.RoomStatus;
import com.eduhub.scheduling.domain.enums.TimetablePlanState;
import com.eduhub.scheduling.domain.model.*;
import com.eduhub.scheduling.domain.model.ModuleClass;
import com.eduhub.scheduling.domain.model.Room;
import com.eduhub.scheduling.domain.model.Semester;
import com.eduhub.scheduling.domain.model.TimetableProblem;
import com.eduhub.scheduling.domain.repository.*;
import com.eduhub.scheduling.domain.repository.ClassScheduleRepository;
import com.eduhub.scheduling.domain.repository.RoomRepository;
import com.eduhub.scheduling.domain.repository.TimetablePlanRepository;
import com.eduhub.scheduling.infrastructure.config.TimetablingSettings;
import com.eduhub.scheduling.infrastructure.persistence.TimetablePlanCodec;
import com.eduhub.shared.exception.ErrorCode;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import tools.jackson.databind.json.JsonMapper;

class TimetableSnapshotServiceTest {
    private final CurriculumFacade.ClassOpening curriculum = mock(CurriculumFacade.ClassOpening.class);
    private final PeopleFacade.Scheduling people = mock(PeopleFacade.Scheduling.class);
    private final RoomRepository rooms = mock(RoomRepository.class);
    private final ClassScheduleRepository schedules = mock(ClassScheduleRepository.class);
    private final TimetablePlanRepository plans = mock(TimetablePlanRepository.class);
    private final TimetablePlanCodec codec =
            new TimetablePlanCodec(JsonMapper.builder().build());
    private final TimetableSnapshotService service =
            new TimetableSnapshotService(curriculum, people, rooms, schedules, plans, codec, new TimetablingSettings());
    private final Semester semester = Semester.builder()
            .startDate(LocalDate.of(2027, 8, 7))
            .endDate(LocalDate.of(2027, 12, 31))
            .build();

    @Test
    void reportsMissingOfficialTeachingPeriodsInsteadOfInferringFromCredits() {
        var moduleClass = moduleClass();
        when(curriculum.requireOpenableSubjects(Set.of(1L)))
                .thenReturn(List.of(
                        SubjectSimpleResponse.builder().id(1L).credits(3).build()));
        assertThatThrownBy(() -> service.loadSchedulingProblem(semester, List.of(moduleClass)))
                .isInstanceOfSatisfying(TimetableException.class, exception -> {
                    assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.TIMETABLE_INVALID_INPUT);
                    assertThat(exception.getErrors())
                            .anyMatch(error -> error.getField().equals("subjects[1].totalTeachingPeriods"));
                });
        verifyNoInteractions(schedules, plans);
    }

    @Test
    void reportsAllClassAndCalendarErrorsBeforeReadingSchedules() {
        var moduleClass = moduleClass();
        semester.setEndDate(LocalDate.of(2027, 8, 8));
        when(curriculum.requireOpenableSubjects(Set.of(1L)))
                .thenReturn(List.of(SubjectSimpleResponse.builder()
                        .id(1L)
                        .subjectCode("CS1")
                        .totalTeachingPeriods(45)
                        .build()));

        assertThatThrownBy(() -> service.loadSchedulingProblem(semester, List.of(moduleClass)))
                .isInstanceOfSatisfying(TimetableException.class, exception -> {
                    assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.TIMETABLE_INVALID_INPUT);
                    assertThat(exception.getErrors())
                            .extracting(error -> error.getField())
                            .containsExactly("subjects[1]", "subjects[1]", "moduleClasses[100]", "startDate");
                });
        verifyNoInteractions(schedules, plans);
    }

    @Test
    void keepsAllExistingSchedulesFixedWithoutReceivingPinnedIdsFromTheCaller() {
        var scheduledClass = moduleClass();
        scheduledClass.applyTeachingAssignment(201L);
        var openedClass = moduleClass();
        openedClass.setId(101L);
        openedClass.applyTeachingAssignment(201L);
        openedClass.openRegistration();
        var newClass = moduleClass();
        newClass.setId(102L);
        when(curriculum.requireOpenableSubjects(Set.of(1L)))
                .thenReturn(List.of(SubjectSimpleResponse.builder()
                        .id(1L)
                        .subjectCode("CS1")
                        .credits(3)
                        .totalTeachingPeriods(6)
                        .build()));
        when(people.findEligibleLecturers(Set.of(1L)))
                .thenReturn(List.of(new TimetableLecturerResponse(201L, "Giảng viên", Set.of(1L))));
        var room = Room.builder()
                .roomCode("101-TA1")
                .capacity(60)
                .status(RoomStatus.ACTIVE)
                .build();
        room.setId(501L);
        when(rooms.findAllByDeletedFalseAndStatusOrderByIdAsc(RoomStatus.ACTIVE))
                .thenReturn(List.of(room));
        var previousAllocation = TimetableTestData.allocation(TimetableTestData.problem(1, 2, 6));
        var officialSchedules = previousAllocation.sessions().stream()
                .map(session -> ClassSchedule.builder()
                        .moduleClass(session.moduleClassId().equals(100L) ? scheduledClass : openedClass)
                        .room(room)
                        .dayOfWeek(session.date().getDayOfWeek().getValue() + 1)
                        .lessonOrderStart((session.shift() - 1) * 3 + 1)
                        .lessonOrderEnd(session.shift() * 3)
                        .startDate(session.date())
                        .endDate(session.date())
                        .build())
                .toList();
        when(schedules.findAll(org.mockito.ArgumentMatchers.<Specification<ClassSchedule>>any(), any(Sort.class)))
                .thenReturn(officialSchedules, List.of());
        when(plans.findFirstBySemesterIdAndStateAndDeletedFalseOrderByAppliedAtDesc(7L, TimetablePlanState.APPLIED))
                .thenReturn(Optional.of(TimetablePlan.builder()
                        .allocationJson(codec.write(previousAllocation))
                        .build()));

        var problem = service.loadSchedulingProblem(semester, List.of(scheduledClass, openedClass, newClass));
        assertThat(problem.pinnedModuleClassIds()).containsExactly(100L, 101L);
        assertThat(problem.previousAllocation()).isEqualTo(previousAllocation);
        assertThat(problem.classes())
                .extracting(TimetableProblem.ClassRequirement::moduleClassId)
                .containsExactly(100L, 101L, 102L);
        assertThat(codec.fingerprint(codec.read(codec.write(problem), TimetableProblem.class)))
                .isEqualTo(codec.fingerprint(problem));
        assertThat(problem.lecturers().getFirst().lecturerId()).isEqualTo(201L);
    }

    private ModuleClass moduleClass() {
        semester.setId(7L);
        var subject = Subject.builder().credits(3).build();
        subject.setId(1L);
        var moduleClass = ModuleClass.builder()
                .semester(semester)
                .subjectId(subject.getId())
                .moduleClassCode("MC_7_CS1_001")
                .maxCapacity(60)
                .status(ModuleClassStatus.UNSCHEDULED)
                .build();
        moduleClass.setId(100L);
        return moduleClass;
    }
}
