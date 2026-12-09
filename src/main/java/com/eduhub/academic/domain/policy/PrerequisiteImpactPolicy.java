package com.eduhub.academic.domain.policy;

import com.eduhub.academic.domain.enums.AcademicRequirementStatus;
import java.util.*;

/** Đối chiếu hai mốc đã đạt và duyệt đồ thị thuần; không truy vấn hoặc áp giả định lên điểm thật. */
public final class PrerequisiteImpactPolicy {
    private PrerequisiteImpactPolicy() {}

    public record Requirement(Long subjectId, Boolean passedBeforeSemester) {}

    public record DependencyPath(List<Long> subjectIds, AcademicRequirementStatus status) {}

    public record Analysis(
            AcademicRequirementStatus prerequisiteStatus,
            List<Requirement> prerequisites,
            boolean failureAssumptionApplicable,
            AcademicRequirementStatus impactStatus,
            List<DependencyPath> affectedPaths,
            boolean consistentGraph,
            boolean limited) {}

    public static Analysis analyze(
            Long subjectId,
            Map<Long, List<Long>> prerequisitesBySubjectId,
            Set<Long> passedBeforeSemester,
            Set<Long> passedThroughSemester,
            boolean historyComplete,
            boolean graphComplete,
            int maximumPaths,
            int maximumPathLength) {
        boolean consistent = isAcyclic(prerequisitesBySubjectId);
        boolean completeGraph = graphComplete && consistent;
        var requirements = listEntryRequirements(
                prerequisitesBySubjectId.getOrDefault(subjectId, List.of()), passedBeforeSemester, historyComplete);
        var entryStatus = evaluateEntryRequirements(requirements, completeGraph);
        if (passedThroughSemester.contains(subjectId))
            return new Analysis(
                    entryStatus,
                    requirements,
                    false,
                    AcademicRequirementStatus.SATISFIED,
                    List.of(),
                    consistent,
                    false);
        if (!consistent)
            return new Analysis(
                    entryStatus,
                    requirements,
                    true,
                    AcademicRequirementStatus.INSUFFICIENT_DATA,
                    List.of(),
                    false,
                    false);

        var affected = findAffectedPaths(
                subjectId,
                prerequisitesBySubjectId,
                passedThroughSemester,
                historyComplete && completeGraph,
                maximumPaths,
                maximumPathLength);
        var impactStatus = !historyComplete || !completeGraph || affected.limited()
                ? AcademicRequirementStatus.INSUFFICIENT_DATA
                : affected.paths().isEmpty() ? AcademicRequirementStatus.SATISFIED : AcademicRequirementStatus.BLOCKED;
        return new Analysis(entryStatus, requirements, true, impactStatus, affected.paths(), true, affected.limited());
    }

    private static List<Requirement> listEntryRequirements(
            List<Long> prerequisiteIds, Set<Long> passedBeforeSemester, boolean historyComplete) {
        return prerequisiteIds.stream()
                .distinct()
                .sorted()
                .map(prerequisiteId -> new Requirement(
                        prerequisiteId,
                        passedBeforeSemester.contains(prerequisiteId)
                                ? Boolean.TRUE
                                : historyComplete ? Boolean.FALSE : null))
                .toList();
    }

    private static AcademicRequirementStatus evaluateEntryRequirements(
            List<Requirement> requirements, boolean completeGraph) {
        if (requirements.stream().anyMatch(requirement -> Boolean.FALSE.equals(requirement.passedBeforeSemester())))
            return AcademicRequirementStatus.BLOCKED;
        if (!completeGraph || requirements.stream().anyMatch(requirement -> requirement.passedBeforeSemester() == null))
            return AcademicRequirementStatus.INSUFFICIENT_DATA;
        return AcademicRequirementStatus.SATISFIED;
    }

    private static Map<Long, Set<Long>> indexDependentsByPrerequisiteId(
            Map<Long, List<Long>> prerequisitesBySubjectId) {
        var dependentsByPrerequisiteId = new TreeMap<Long, Set<Long>>();
        prerequisitesBySubjectId.forEach(
                (dependentId, prerequisites) -> prerequisites.forEach(prerequisiteId -> dependentsByPrerequisiteId
                        .computeIfAbsent(prerequisiteId, ignored -> new TreeSet<>())
                        .add(dependentId)));
        return dependentsByPrerequisiteId;
    }

    private static AffectedPaths findAffectedPaths(
            Long subjectId,
            Map<Long, List<Long>> prerequisitesBySubjectId,
            Set<Long> passedThroughSemester,
            boolean dataComplete,
            int maximumPaths,
            int maximumPathLength) {
        var dependentsByPrerequisiteId = indexDependentsByPrerequisiteId(prerequisitesBySubjectId);
        var pendingPaths = new ArrayDeque<List<Long>>();
        pendingPaths.add(List.of(subjectId));
        Set<Long> visited = new HashSet<>();
        visited.add(subjectId);
        var affectedPaths = new ArrayList<DependencyPath>();
        boolean limited = false;
        while (!pendingPaths.isEmpty()) {
            var path = pendingPaths.removeFirst();
            var dependents = dependentsByPrerequisiteId.getOrDefault(path.getLast(), Set.of());
            for (var dependentId : dependents) {
                // Kết quả đã đạt vẫn thỏa tiên quyết; không lan truyền giả định trượt xuyên qua môn đã hoàn thành.
                if (passedThroughSemester.contains(dependentId) || !visited.add(dependentId)) continue;
                if (affectedPaths.size() >= maximumPaths || path.size() >= maximumPathLength) {
                    limited = true;
                    continue;
                }
                var extendedPath = new ArrayList<>(path);
                extendedPath.add(dependentId);
                var immutablePath = List.copyOf(extendedPath);
                affectedPaths.add(new DependencyPath(
                        immutablePath,
                        dataComplete
                                ? AcademicRequirementStatus.BLOCKED
                                : AcademicRequirementStatus.INSUFFICIENT_DATA));
                pendingPaths.add(immutablePath);
            }
        }
        return new AffectedPaths(List.copyOf(affectedPaths), limited);
    }

    public static boolean isAcyclic(Map<Long, List<Long>> prerequisitesBySubjectId) {
        var dependencyCounts = new HashMap<Long, Integer>();
        var dependentsById = new HashMap<Long, Set<Long>>();
        prerequisitesBySubjectId.forEach((subjectId, prerequisites) -> {
            dependencyCounts.putIfAbsent(subjectId, 0);
            for (var prerequisiteId : new HashSet<>(prerequisites)) {
                dependencyCounts.putIfAbsent(prerequisiteId, 0);
                dependencyCounts.merge(subjectId, 1, Integer::sum);
                dependentsById
                        .computeIfAbsent(prerequisiteId, ignored -> new HashSet<>())
                        .add(subjectId);
            }
        });
        var availableSubjects = new ArrayDeque<Long>();
        dependencyCounts.forEach((subjectId, count) -> {
            if (count == 0) availableSubjects.add(subjectId);
        });
        int visitedCount = 0;
        while (!availableSubjects.isEmpty()) {
            var subjectId = availableSubjects.removeFirst();
            visitedCount++;
            for (var dependentId : dependentsById.getOrDefault(subjectId, Set.of()))
                if (dependencyCounts.merge(dependentId, -1, Integer::sum) == 0) availableSubjects.add(dependentId);
        }
        return visitedCount == dependencyCounts.size();
    }

    private record AffectedPaths(List<DependencyPath> paths, boolean limited) {}
}
