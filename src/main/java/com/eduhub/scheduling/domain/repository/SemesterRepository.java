package com.eduhub.scheduling.domain.repository;

import com.eduhub.scheduling.domain.model.Semester;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SemesterRepository extends JpaRepository<Semester, Long>, JpaSpecificationExecutor<Semester> {
    // Khóa theo transaction, kể cả khi bảng kỳ chưa có dòng để khóa.
    @Query(value = "select 1 from pg_advisory_xact_lock(:lockKey)", nativeQuery = true)
    int lockSemesterCalendar(@Param("lockKey") long lockKey);

    Optional<Semester> findFirstByDeletedFalseOrderByStartDateDescIdDesc();

    List<Semester> findAllByIdInAndDeletedFalseOrderByStartDateDescIdDesc(Collection<Long> ids);

    @Query("select semester from Semester semester where semester.deleted = false "
            + "and ((semester.startDate <= :today and semester.endDate >= :today) "
            + "or (semester.registrationStart <= :today and semester.registrationEnd >= :today)) "
            + "order by semester.startDate desc, semester.id desc")
    List<Semester> findCurrentSemesterCandidates(@Param("today") LocalDate today);

    boolean existsBySemesterName(String semesterName);

    boolean existsBySemesterNameAndIdNot(String semesterName, Long id);

    Optional<Semester> findByIdAndDeletedFalse(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Semester> findForUpdateByIdAndDeletedFalse(Long id);

    @Lock(LockModeType.PESSIMISTIC_READ)
    Optional<Semester> findForRegistrationByIdAndDeletedFalse(Long id);
}
