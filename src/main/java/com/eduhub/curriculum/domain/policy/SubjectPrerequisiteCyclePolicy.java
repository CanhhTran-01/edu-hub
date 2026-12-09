package com.eduhub.curriculum.domain.policy;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Tìm đường đi khép kín trong đồ thị tiên quyết đã được chuẩn bị theo thứ tự duyệt. */
public final class SubjectPrerequisiteCyclePolicy {
    private SubjectPrerequisiteCyclePolicy() {}

    public static List<Long> findFirstCycle(Map<Long, List<Long>> prerequisitesBySubjectId) {
        // B4: chạy DFS từ mọi đỉnh
        Set<Long> visitedSubjectIds = new HashSet<>();
        for (Long subjectId : prerequisitesBySubjectId.keySet()) {
            List<Long> cycle =
                    findCycleFrom(subjectId, prerequisitesBySubjectId, visitedSubjectIds, new LinkedHashSet<>());
            if (!cycle.isEmpty()) {
                return cycle;
            }
        }
        return List.of();
    }

    private static List<Long> findCycleFrom(
            Long subjectId,
            Map<Long, List<Long>> prerequisitesBySubjectId,
            Set<Long> visitedSubjectIds,
            LinkedHashSet<Long> currentPath) {

        // Gặp lại một đỉnh đang nằm trên đường đi nghĩa là có chu trình
        if (currentPath.contains(subjectId)) {
            List<Long> visitedPath = new ArrayList<>(currentPath);
            List<Long> cycle = new ArrayList<>(visitedPath.subList(visitedPath.indexOf(subjectId), visitedPath.size()));
            cycle.add(subjectId); // thêm id vào cuối để khép vòng, ví dụ [A, B, C, A]
            return cycle;
        }

        // Đỉnh đã thăm xong ở nhánh khác và không dẫn tới chu trình thì bỏ qua
        if (!visitedSubjectIds.add(subjectId)) {
            return List.of();
        }

        currentPath.add(subjectId);

        // Thêm đỉnh vào đường đi, đệ quy vào từng môn tiên quyết
        // nhánh nào trả về chu trình thì trả ngược lên
        for (Long prerequisiteId : prerequisitesBySubjectId.getOrDefault(subjectId, List.of())) {
            List<Long> cycle = findCycleFrom(prerequisiteId, prerequisitesBySubjectId, visitedSubjectIds, currentPath);
            if (!cycle.isEmpty()) {
                return cycle;
            }
        }

        // duyệt xong mà không thấy thì gỡ đỉnh khỏi path (backtrack) và trả về rỗng
        currentPath.remove(subjectId);
        return List.of();
    }
}
