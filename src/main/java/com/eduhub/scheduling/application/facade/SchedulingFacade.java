package com.eduhub.scheduling.application.facade;

import com.eduhub.scheduling.api.dto.response.ClassScheduleConflictResponse;
import com.eduhub.scheduling.api.dto.response.ModuleClassGradingResponse;
import com.eduhub.scheduling.api.dto.response.ModuleClassResponse;
import com.eduhub.scheduling.api.dto.response.SemesterResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public interface SchedulingFacade {
    interface AcademicCalendar {
        Optional<SemesterResponse> findCurrentSemester();

        List<SemesterResponse> findSemestersByIds(Set<Long> semesterIds);

        SemesterResponse findSemester(Long semesterId);
    }

    interface Grading {
        ModuleClassGradingResponse findModuleClassForGrading(Long moduleClassId);

        /** Khóa đọc kỳ rồi khóa ghi lớp trong transaction của consumer, không kiểm tra thời gian đăng ký. */
        ModuleClassGradingResponse lockModuleClassForGrading(Long moduleClassId);
    }

    interface Registration {
        Optional<SemesterResponse> findLatestSemesterForRegistrationPage(LocalDate today);

        List<ClassScheduleConflictResponse> findScheduleConflicts(Long targetClassId, Set<Long> registeredClassIds);

        Long findSemesterIdByModuleClassId(Long moduleClassId);

        SemesterResponse findSemester(Long semesterId);

        SemesterResponse lockSemester(Long semesterId);

        ModuleClassResponse lockModuleClass(Long moduleClassId);

        List<ModuleClassResponse> findOpenClasses(Long semesterId, Set<Long> subjectIds);

        Map<Long, String> findLecturerNamesByModuleClassIds(Set<Long> moduleClassIds);

        void reserveSeat(Long moduleClassId);

        void releaseSeat(Long moduleClassId);
    }

    interface TeachingAssignments {
        boolean hasPublishedClassesForSubject(Long subjectId);

        boolean hasUnfinishedScheduledClassesForSubject(Long subjectId);

        Set<Long> findRequiredTeachingSubjectIds(Long lecturerId);
    }

    interface RoomCapacity {
        long countSuitableRooms(int requiredCapacity);
    }
}
