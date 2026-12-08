package com.eduhub.scheduling.infrastructure.solver;

import static org.assertj.core.api.Assertions.*;

import ai.timefold.solver.core.api.solver.SolverFactory;
import com.eduhub.scheduling.TimetableTestData;
import com.eduhub.scheduling.domain.model.TimetableProblem;
import com.eduhub.scheduling.domain.policy.TimetablePolicy;
import com.eduhub.scheduling.infrastructure.config.TimetablingConfiguration;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class TimetableSolverTest {
    @Test
    void solvesSmallProblemWithoutSpringOrDatabase() {
        var problem = TimetableTestData.problem(2, 2, 9);
        var solver = SolverFactory.<TimetableSolution>create(
                        TimetablingConfiguration.solverConfig(Duration.ofMillis(300)))
                .buildSolver();
        var solution = solver.solve(TimetableSolutionFactory.create(problem));
        var assessment = TimetablePolicy.assess(problem, solution.toAllocation(), true);
        assertThat(assessment.violations()).isEmpty();
        assertThat(solution.getScore().isFeasible()).isTrue();
        assertThat(solution.toAllocation().sessions()).hasSize(12);
    }

    @Test
    void repairsResourceConflictsInsteadOfRelyingOnInitialAssignment() {
        var problem = TimetableTestData.problem(1, 2, 6);
        var initial = TimetableSolutionFactory.create(problem);
        initial.getClasses()
                .get(1)
                .setLecturerId(initial.getClasses().getFirst().getLecturerId());
        initial.getSessions().get(2).setSlot(initial.getSessions().getFirst().getSlot());
        initial.getSessions().get(2).setRoomId(initial.getSessions().getFirst().getRoomId());
        assertThat(TimetablePolicy.assess(problem, initial.toAllocation(), true).isFeasible())
                .isFalse();
        var solution = SolverFactory.<TimetableSolution>create(
                        TimetablingConfiguration.solverConfig(Duration.ofMillis(500)))
                .buildSolver()
                .solve(initial);
        assertThat(TimetablePolicy.assess(problem, solution.toAllocation(), true)
                        .violations())
                .isEmpty();
    }

    @Test
    void schedulesRepresentativeSixteenClassesWithAllTeachingSessions() {
        var problem = TimetableTestData.problem(8, 2, 45);
        var solution = SolverFactory.<TimetableSolution>create(
                        TimetablingConfiguration.solverConfig(Duration.ofSeconds(1)))
                .buildSolver()
                .solve(TimetableSolutionFactory.create(problem));
        assertThat(TimetablePolicy.assess(problem, solution.toAllocation(), true)
                        .violations())
                .isEmpty();
        assertThat(solution.toAllocation().sessions()).hasSize(240);
    }

    @Test
    void schedulesAnAdditionalClassWithoutMovingAnyOfficialSessionOrPhaseBoundary() {
        var originalProblem = TimetableTestData.problem(2, 1, 9);
        var original = TimetableTestData.allocation(originalProblem);
        var additionalClass =
                TimetableTestData.problem(2, 2, 9).classes().get(1).withModuleClassId(-1L);
        var problem = new TimetableProblem(
                originalProblem.semesterId(),
                originalProblem.startDate(),
                originalProblem.endDate(),
                originalProblem.registrationStart(),
                originalProblem.registrationEnd(),
                List.of(
                        originalProblem.classes().getFirst(),
                        originalProblem.classes().getLast(),
                        additionalClass),
                originalProblem.lecturers(),
                originalProblem.rooms(),
                originalProblem.existingSessions(),
                originalProblem.replacedSessions(),
                Set.of(100L, 200L),
                original);
        var solution = SolverFactory.<TimetableSolution>create(
                        TimetablingConfiguration.solverConfig(Duration.ofMillis(300)))
                .buildSolver()
                .solve(TimetableSolutionFactory.create(problem));
        var allocation = solution.toAllocation();
        assertThat(TimetablePolicy.assess(problem, allocation, true).violations())
                .isEmpty();
        assertThat(allocation.sessions())
                .filteredOn(session -> problem.pinnedModuleClassIds().contains(session.moduleClassId()))
                .containsExactlyInAnyOrderElementsOf(original.sessions());
        assertThat(allocation.sessions())
                .filteredOn(session -> session.moduleClassId().equals(additionalClass.moduleClassId()))
                .hasSize(3);
        assertThat(allocation.phaseTwoStart()).isEqualTo(original.phaseTwoStart());
    }
}
