package com.eduhub.edu_hub.admission.domain.policy;

import static org.assertj.core.api.Assertions.*;

import com.eduhub.edu_hub.admission.domain.model.ClassDivisionScenario;
import com.eduhub.edu_hub.shared.exception.BaseException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AdmissionCapacityPolicyTest {

    @Test
    void describesTheActualFrozenClassSizesInsteadOfRecomputingAnEvenScenario() {
        var scenario = new AdmissionCapacityPolicy().describeClassSizes(List.of(50, 35, 50), 40, 50, 15, 3, true);
        assertThat(scenario.targetSizes()).containsExactly(50, 35, 50);
        assertThat(scenario.belowMinimum()).isTrue();
        assertThat(scenario.level()).isEqualTo("BELOW_MINIMUM");
    }

    private final AdmissionCapacityPolicy policy = new AdmissionCapacityPolicy();

    @Test
    void offersEveryNormalScenarioAndOnlyRecommendsFewestClasses() {
        var scenarios = policy.generateScenarios(200, 40, 50, 15, 20);
        assertThat(scenarios).extracting(ClassDivisionScenario::classCount).containsExactly(4, 5);
        assertThat(scenarios.getFirst().targetSizes()).containsExactly(50, 50, 50, 50);
        assertThat(scenarios.getLast().targetSizes()).containsExactly(40, 40, 40, 40, 40);
        assertThat(scenarios.getFirst().recommended()).isTrue();
        assertThat(scenarios.getLast().recommended()).isFalse();
    }

    @Test
    void usesOneReserveSeatForOneHundredAndOneStudents() {
        var scenarios = policy.generateScenarios(101, 40, 50, 15, 2);
        var recommended = scenarios.getFirst();
        assertThat(recommended.targetSizes()).containsExactly(51, 50);
        assertThat(recommended.reserveUsed()).isEqualTo(1);
        assertThat(recommended.level()).isEqualTo("RESERVE");
        assertThat(scenarios.getLast().targetSizes()).containsExactly(34, 34, 33);
    }

    @Test
    void recommendsBelowMinimumWhenNeitherNormalNorReserveCanWork() {
        assertThat(policy.generateScenarios(70, 40, 50, 15, 2).getFirst().targetSizes())
                .containsExactly(35, 35);
        assertThat(policy.generateScenarios(30, 40, 50, 15, 1).getFirst().targetSizes())
                .containsExactly(30);
        assertThat(policy.generateScenarios(0, 40, 50, 15, 0)).isEmpty();
    }

    @Test
    void offersReserveAsAnExplicitAlternativeWhileRecommendingTheNormalScenario() {
        var scenarios = policy.generateScenarios(120, 40, 50, 15, 10);
        assertThat(scenarios).hasSize(2);
        assertThat(scenarios.getFirst().classCount()).isEqualTo(3);
        assertThat(scenarios.getFirst().recommended()).isTrue();
        assertThat(scenarios.getLast().targetSizes()).containsExactly(60, 60);
        assertThat(scenarios.getLast().recommended()).isFalse();
    }

    @Test
    void warnsAboutRoomsEvenWhenNoReserveSeatsAreCurrentlyUsed() {
        var scenario = policy.generateScenarios(200, 40, 50, 15, 3).getFirst();
        assertThat(scenario.requiredRoomCapacity()).isEqualTo(65);
        assertThat(scenario.insufficientRooms()).isTrue();
    }

    @Test
    void requiresExplicitReserveAcceptanceAndReasonBelowMinimum() {
        var reserve = policy.generateScenarios(101, 40, 50, 15, 20).getFirst();
        assertThatThrownBy(() -> policy.requireScenarioAcceptance(reserve, false, false, null))
                .isInstanceOf(BaseException.class);
        policy.requireScenarioAcceptance(reserve, true, false, null);
        var below = policy.generateScenarios(30, 40, 50, 15, 20).getFirst();
        assertThatThrownBy(() -> policy.requireScenarioAcceptance(below, false, true, " "))
                .isInstanceOf(BaseException.class);
        policy.requireScenarioAcceptance(below, false, true, "Chấp nhận nhóm tuyển sinh nhỏ");
        assertThatThrownBy(() -> policy.buildScenario(70, 1, 40, 50, 15, 20, true))
                .isInstanceOf(BaseException.class);
    }

    @ParameterizedTest
    @CsvSource({"0,50,15", "51,50,15", "40,50,-1", "40,90,10"})
    void rejectsInvalidCapacityConfiguration(int minimum, int maximum, int reserve) {
        assertThatThrownBy(() -> policy.validateCapacityLimits(minimum, maximum, reserve))
                .isInstanceOf(BaseException.class);
    }

    @Test
    void everyScenarioPreservesPopulationAndDistributesRemainderAcrossFirstClasses() {
        for (int total = 1; total <= 400; total++) {
            for (var scenario : policy.generateScenarios(total, 20, 30, 5, 100)) {
                List<Integer> sizes = scenario.targetSizes();
                assertThat(sizes.stream().mapToInt(Integer::intValue).sum()).isEqualTo(total);
                assertThat(sizes.getFirst() - sizes.getLast()).isBetween(0, 1);
                assertThat(sizes).isSortedAccordingTo(java.util.Comparator.reverseOrder());
                assertThat(sizes.getFirst()).isLessThanOrEqualTo(35);
                assertThat(policy.calculateScenarioClassSizes(total, List.of(), scenario.classCount(), 20, 30, 5))
                        .isEqualTo(sizes);
            }
        }
        assertThat(policy.generateScenarios(Integer.MAX_VALUE, 1, 50, 15, 1)).isEmpty();
    }

    @Test
    void calculatesTheRequestedNormalClassCount() {
        assertThat(policy.calculateScenarioClassSizes(83, List.of(), 2, 40, 50, 15))
                .containsExactly(42, 41);
    }

    @Test
    void opensANormalClassBeforeUsingAdditionalReserveSeats() {
        assertThat(policy.generateScenarios(140, List.of(50, 50), 40, 50, 15, 3)
                        .getFirst()
                        .targetSizes())
                .containsExactly(50, 50, 40);
    }

    @Test
    void keepsEnrolledStudentsWhileUsingReserveWhenNoNormalAllocationExists() {
        assertThat(policy.calculateScenarioClassSizes(110, List.of(50, 50), 2, 40, 50, 15))
                .containsExactly(55, 55);
    }

    @Test
    void permitsAnUnderfilledNewClassWhenExistingReserveCannotFitTheSupplement() {
        assertThat(policy.calculateScenarioClassSizes(135, List.of(50, 50), 3, 40, 50, 15))
                .containsExactly(50, 50, 35);
    }

    @Test
    void considersTheWholePendingPopulationInsteadOfFillingOldClassesFirst() {
        assertThat(policy.generateScenarios(130, List.of(45, 45), 40, 50, 15, 3)
                        .getFirst()
                        .targetSizes())
                .containsExactly(45, 45, 40);
    }

    @Test
    void doesNotRequireMovingPreviouslyEnrolledReserveStudents() {
        assertThat(policy.generateScenarios(160, List.of(60, 60), 40, 50, 15, 3)
                        .getFirst()
                        .targetSizes())
                .containsExactly(60, 60, 40);
    }

    @Test
    void returnsNoScenariosBeyondTheClassIdentifierLimit() {
        assertThat(policy.generateScenarios(9901, List.of(), 40, 50, 15, 99)).isEmpty();
    }

    @Test
    void offersBothReserveAndUnderfilledChoicesWithoutMovingEnrolledStudents() {
        var scenarios = policy.generateScenarios(110, List.of(50, 50), 40, 50, 15, 3);
        assertThat(scenarios).extracting(ClassDivisionScenario::classCount).containsExactly(2, 3);
        assertThat(scenarios.getLast().targetSizes()).containsExactly(50, 50, 10);
        assertThat(scenarios.getLast().belowMinimum()).isTrue();
        for (var scenario : scenarios) {
            assertThat(policy.calculateScenarioClassSizes(110, List.of(50, 50), scenario.classCount(), 40, 50, 15))
                    .isEqualTo(scenario.targetSizes());
        }
    }

    @Test
    void rejectsCountsThatCannotAccommodateEnrolledClassesOrCreateUnnecessaryTinyClasses() {
        assertThat(policy.calculateScenarioClassSizes(110, List.of(50, 50), 1, 40, 50, 15))
                .isEmpty();
        assertThat(policy.calculateScenarioClassSizes(110, List.of(50, 50), 4, 40, 50, 15))
                .isEmpty();
        assertThat(policy.calculateScenarioClassSizes(120, List.of(), 4, 40, 50, 15))
                .isEmpty();
        assertThat(policy.calculateScenarioClassSizes(120, List.of(), 100, 40, 50, 15))
                .isEmpty();
    }
}
