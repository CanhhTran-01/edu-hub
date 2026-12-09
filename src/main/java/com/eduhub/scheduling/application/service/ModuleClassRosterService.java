package com.eduhub.scheduling.application.service;

import com.eduhub.curriculum.api.dto.response.SubjectSimpleResponse;
import com.eduhub.curriculum.application.facade.CurriculumFacade;
import com.eduhub.enrollment.application.facade.EnrollmentFacade;
import com.eduhub.identity.application.facade.IdentityFacade;
import com.eduhub.identity.domain.enums.AccessTokenPurpose;
import com.eduhub.people.api.dto.response.LecturerDetailResponse;
import com.eduhub.people.application.facade.PeopleFacade;
import com.eduhub.scheduling.api.dto.request.ModuleClassRosterSearchRequest;
import com.eduhub.scheduling.api.dto.response.ModuleClassRosterResponse;
import com.eduhub.scheduling.api.dto.response.ModuleClassSimpleResponse;
import com.eduhub.scheduling.api.mapper.ModuleClassResponseMapper;
import com.eduhub.scheduling.application.exception.ModuleClassRosterException;
import com.eduhub.scheduling.application.specification.ModuleClassSpecification;
import com.eduhub.scheduling.application.validation.SchedulingRequestValidator;
import com.eduhub.scheduling.domain.enums.ModuleClassStatus;
import com.eduhub.scheduling.domain.model.ModuleClass;
import com.eduhub.scheduling.domain.policy.ModuleClassRosterAccessPolicy;
import com.eduhub.scheduling.domain.repository.ModuleClassRepository;
import com.eduhub.scheduling.domain.repository.SemesterRepository;
import com.eduhub.shared.common.PageResponse;
import com.eduhub.shared.exception.ErrorCode;
import com.eduhub.shared.mapper.PageMapper;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Đọc danh sách/chi tiết theo phạm vi người dùng; bản chụp DTO không chứa entity hoặc proxy. */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ModuleClassRosterService {
    private final IdentityFacade identityFacade;
    private final PeopleFacade.Scheduling peopleFacade;
    private final CurriculumFacade.ClassOpening curriculumFacade;
    private final EnrollmentFacade.ClassRoster enrollmentFacade;
    private final SemesterRepository semesterRepository;
    private final ModuleClassRepository moduleClassRepository;
    private final ModuleClassApplicationService moduleClassApplicationService;
    private final SchedulingRequestValidator requestValidator;

    private record RosterActor(Long userId, String role, Long lecturerId) {}

    public PageResponse<ModuleClassSimpleResponse> searchClasses(
            Jwt principal, Long semesterId, ModuleClassRosterSearchRequest request) {
        var actor = requireRosterActor(principal);
        requirePositiveId(semesterId);
        requestValidator.requireValidRequest(request, () -> new ModuleClassRosterException(ErrorCode.VALIDATION_ERROR));
        semesterRepository
                .findByIdAndDeletedFalse(semesterId)
                .orElseThrow(() -> new ModuleClassRosterException(ErrorCode.SEMESTER_NOT_FOUND));

        String keyword = request.getKeyword();
        // Tìm môn trong module sở hữu trước khi phân trang lớp; tổng số phần tử vẫn được tính tại DB.
        Set<Long> matchingSubjectIds =
                keyword == null || keyword.isBlank() ? Set.of() : curriculumFacade.findSubjectIdsByKeyword(keyword);
        var moduleClassPage = moduleClassRepository.findAll(
                ModuleClassSpecification.matchesRosterCriteria(
                        semesterId, actor.lecturerId(), keyword, matchingSubjectIds),
                PageRequest.of(request.getPage(), request.getSize(), Sort.by(Sort.Direction.DESC, "id")));
        return mapRosterClassPage(moduleClassPage);
    }

    private PageResponse<ModuleClassSimpleResponse> mapRosterClassPage(Page<ModuleClass> moduleClassPage) {
        if (moduleClassPage.isEmpty())
            return PageMapper.toPageResponse(
                    new PageImpl<>(List.of(), moduleClassPage.getPageable(), moduleClassPage.getTotalElements()));

        var subjectsById = curriculumFacade
                .findSubjectsByIds(moduleClassPage.stream()
                        .map(moduleClass -> moduleClass.getSubjectId())
                        .collect(Collectors.toSet()))
                .stream()
                .collect(Collectors.toMap(SubjectSimpleResponse::getId, subject -> subject));
        var lecturerIds = moduleClassPage.stream()
                .map(moduleClass -> moduleClass.getLecturerId())
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        var lecturerNamesById = lecturerIds.isEmpty()
                ? java.util.Map.<Long, String>of()
                : peopleFacade.findLecturersByIds(lecturerIds).stream()
                        .collect(Collectors.toMap(LecturerDetailResponse::getId, LecturerDetailResponse::getFullName));
        return PageMapper.toPageResponse(moduleClassPage.map(moduleClass ->
                ModuleClassResponseMapper.toSimpleResponse(moduleClass, subjectsById, lecturerNamesById)));
    }

    public ModuleClassRosterResponse findRoster(Jwt principal, Long moduleClassId) {
        var actor = requireRosterActor(principal);
        requirePositiveId(moduleClassId);
        var moduleClass = moduleClassRepository
                .findByIdAndDeletedFalse(moduleClassId)
                .orElseThrow(() -> new ModuleClassRosterException(ErrorCode.MODULE_CLASS_NOT_FOUND));
        Long assignedLecturerId = moduleClass.getLecturerId();
        try {
            ModuleClassRosterAccessPolicy.requireClassAccess(actor.role(), actor.lecturerId(), assignedLecturerId);
        } catch (ModuleClassRosterException exception) {
            log.warn("Từ chối xem danh sách lớp: actorUserId={}, moduleClassId={}", actor.userId(), moduleClassId);
            throw exception;
        }
        if (moduleClass.getSemester().isDeleted()) throw new ModuleClassRosterException(ErrorCode.SEMESTER_NOT_FOUND);
        if (moduleClass.getStatus() == ModuleClassStatus.CANCELLED)
            throw new ModuleClassRosterException(ErrorCode.MODULE_CLASS_CANCELLED);

        // Các facade đọc tham gia cùng transaction để thông tin lớp và danh sách sinh viên cùng bản chụp.
        return new ModuleClassRosterResponse(
                moduleClassApplicationService.findModuleClassById(moduleClassId),
                enrollmentFacade.findStudentsByModuleClassId(moduleClassId));
    }

    private RosterActor requireRosterActor(Jwt principal) {
        if (principal == null) throw new ModuleClassRosterException(ErrorCode.UNAUTHENTICATED);
        if (!AccessTokenPurpose.ACCESS.name().equals(principal.getClaim(AccessTokenPurpose.CLAIM_NAME)))
            throw new ModuleClassRosterException(ErrorCode.FIRST_LOGIN_REQUIRED);
        var currentUser = identityFacade.requireCurrentUser(principal);
        Long lecturerId = ModuleClassRosterAccessPolicy.requiresLecturerAssignment(currentUser.getRole())
                ? peopleFacade
                        .findLecturerIdByUserId(currentUser.getId())
                        .orElseThrow(() -> new ModuleClassRosterException(ErrorCode.UNAUTHORIZED))
                : null;
        return new RosterActor(currentUser.getId(), currentUser.getRole(), lecturerId);
    }

    private void requirePositiveId(Long identifier) {
        if (identifier == null || identifier <= 0) throw new ModuleClassRosterException(ErrorCode.VALIDATION_ERROR);
    }
}
