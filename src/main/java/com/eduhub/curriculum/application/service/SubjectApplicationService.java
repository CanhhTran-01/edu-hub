package com.eduhub.curriculum.application.service;

import com.eduhub.curriculum.api.dto.request.CreateSubjectRequest;
import com.eduhub.curriculum.api.dto.request.SetPrerequisiteRequest;
import com.eduhub.curriculum.api.dto.request.SubjectActionRequest;
import com.eduhub.curriculum.api.dto.request.SubjectSearchRequest;
import com.eduhub.curriculum.api.dto.request.UpdateSubjectRequest;
import com.eduhub.curriculum.api.dto.response.SubjectResponse;
import com.eduhub.curriculum.api.dto.response.SubjectSimpleResponse;
import com.eduhub.curriculum.application.exception.PrerequisiteCycleException;
import com.eduhub.curriculum.application.exception.SubjectException;
import com.eduhub.curriculum.application.exception.SubjectHasDependentsException;
import com.eduhub.curriculum.application.specification.SubjectSpecification;
import com.eduhub.curriculum.domain.enums.SubjectStatus;
import com.eduhub.curriculum.domain.model.Subject;
import com.eduhub.curriculum.domain.model.SubjectPrerequisite;
import com.eduhub.curriculum.domain.policy.SubjectCodePolicy;
import com.eduhub.curriculum.domain.policy.SubjectPrerequisiteCyclePolicy;
import com.eduhub.curriculum.domain.repository.SubjectPrerequisiteRepository;
import com.eduhub.curriculum.domain.repository.SubjectRepository;
import com.eduhub.scheduling.application.facade.SchedulingFacade;
import com.eduhub.shared.common.PageResponse;
import com.eduhub.shared.exception.ErrorCode;
import com.eduhub.shared.mapper.PageMapper;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class SubjectApplicationService {
    private final SubjectRepository subjectRepository;
    private final SubjectPrerequisiteRepository subjectPrerequisiteRepository;
    private final SchedulingFacade.TeachingAssignments teachingAssignments;
    private final Clock clock;
    private final Validator requestValidator;

    @Transactional
    public SubjectResponse createSubject(CreateSubjectRequest request) {
        requireValidSubjectRequest(request);

        // checking
        String subjectCode = SubjectCodePolicy.generateCode(
                request.getSubjectName(), subjectRepository.allocateNextSubjectSequence());
        if (subjectRepository.existsBySubjectCode(subjectCode)) {
            throw new SubjectException(ErrorCode.DUPLICATE_SUBJECT_CODE);
        }
        if (subjectRepository.existsBySubjectName(request.getSubjectName())) {
            throw new SubjectException(ErrorCode.DUPLICATE_SUBJECT_NAME);
        }

        // NOTE: Lấy thời điểm từ Clock chung và giữ metadata audit của học phần theo UTC.
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);

        // update field
        Subject subject = Subject.builder()
                .subjectCode(subjectCode)
                .subjectName(request.getSubjectName())
                .credits(request.getCredits())
                .totalTeachingPeriods(request.getTotalTeachingPeriods())
                .description(request.getDescription())
                .status(SubjectStatus.ACTIVE)
                .build();
        subject.setCreatedAt(now);
        subject.setUpdatedAt(now);

        // lưu lại entity
        Subject savedSubject = subjectRepository.save(subject);
        log.info("Lưu học phần: id={}, code={}", savedSubject.getId(), savedSubject.getSubjectCode());

        return buildSubjectResponse(savedSubject, List.of(), List.of());
    }

    @Transactional
    public SubjectResponse updateSubject(Long subjectId, UpdateSubjectRequest request) {
        requireValidSubjectRequest(request);

        Subject subject = lockSubjectById(subjectId);
        validateSubjectUpdate(subject, request);

        // update field
        subject.setSubjectName(request.getSubjectName());
        subject.setCredits(request.getCredits());
        if (request.getTotalTeachingPeriods() != null)
            subject.setTotalTeachingPeriods(request.getTotalTeachingPeriods());
        subject.setDescription(request.getDescription());
        subject.setUpdatedAt(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));

        // lưu kết quả
        Subject savedSubject = subjectRepository.save(subject);
        log.info("Cập nhật học phần: id={}, code={}", savedSubject.getId(), savedSubject.getSubjectCode());

        return loadSubjectResponse(savedSubject);
    }

    private void validateSubjectUpdate(Subject subject, UpdateSubjectRequest request) {
        // checking
        if (subject.getStatus() != SubjectStatus.ACTIVE) {
            throw new SubjectException(ErrorCode.SUBJECT_NOT_ACTIVE);
        }
        if (request.getSubjectCode() != null && !request.getSubjectCode().equals(subject.getSubjectCode())) {
            throw new SubjectException(ErrorCode.SUBJECT_CODE_IMMUTABLE);
        }
        if (subjectRepository.existsBySubjectNameAndIdNot(request.getSubjectName(), subject.getId())) {
            throw new SubjectException(ErrorCode.DUPLICATE_SUBJECT_NAME);
        }
        // TODO: Kiểm tra điểm và lớp đang mở qua Facade khi enrollment/scheduling sẵn sàng.

        if (subject.getCredits() != request.getCredits()
                && teachingAssignments.hasPublishedClassesForSubject(subject.getId()))
            throw new SubjectException(ErrorCode.SUBJECT_SCHEDULE_IN_USE);

        Integer requestedTeachingPeriods = request.getTotalTeachingPeriods();
        if (requestedTeachingPeriods != null
                && !requestedTeachingPeriods.equals(subject.getTotalTeachingPeriods())
                && teachingAssignments.hasUnfinishedScheduledClassesForSubject(subject.getId()))
            throw new SubjectException(ErrorCode.SUBJECT_SCHEDULE_IN_USE);
    }

    @Transactional
    public SubjectResponse deactivateSubject(Long subjectId, SubjectActionRequest request) {

        // check xem môn này có môn nào cần nó làm tiên quyết không ?
        Subject subject = lockSubjectForRemoval(subjectId, request);

        // deactivate
        subject.setStatus(SubjectStatus.INACTIVE);
        subject.setUpdatedAt(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));

        Subject savedSubject = subjectRepository.save(subject);
        log.info(
                "Ngừng sử dụng học phần: id={}, code={}, reason={}",
                subjectId,
                savedSubject.getSubjectCode(),
                request.getReason());

        return loadSubjectResponse(savedSubject);
    }

    @Transactional
    public void deleteSubject(Long subjectId, SubjectActionRequest request) {

        // check xem môn này có môn nào cần nó làm tiên quyết không ?
        Subject subject = lockSubjectForRemoval(subjectId, request);

        // TODO: Kiểm tra lớp học phần/dữ liệu điểm qua Facade trước khi cho xóa.

        // delete học phần - chỉnh cờ isDeleted
        subject.setDeleted(true);
        subject.setUpdatedAt(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));

        subjectRepository.save(subject);
        log.info(
                "Xóa mềm học phần: id={}, code={}, reason={}",
                subjectId,
                subject.getSubjectCode(),
                request.getReason());
    }

    @Transactional
    public SubjectResponse replaceSubjectPrerequisites(Long subjectId, SetPrerequisiteRequest request) {
        requireValidSubjectRequest(request);
        Map<Long, Subject> subjectsById = lockPrerequisiteGraphSubjects();

        // lôi subject mà client cần lập/gỡ môn tiên quyết cho nó ra
        Subject subject = requireSubjectInGraph(subjectId, subjectsById);
        if (subject.getStatus() != SubjectStatus.ACTIVE) {
            throw new SubjectException(ErrorCode.SUBJECT_NOT_ACTIVE);
        }
        Set<Long> requestedPrerequisiteIds =
                requirePrerequisiteSubjectIds(subjectId, request.getPrerequisiteSubjectIds(), subjectsById);

        // lấy toàn bộ bản ghi tiên quyết check chu trình
        List<SubjectPrerequisite> prerequisiteLinks = subjectPrerequisiteRepository.findAllByDeletedFalse();
        // DFS check chu trình với 4 input:
        // DS môn học, toàn bộ bản ghi tiên quyết trong database, môn cần lập tiên quyết, ds môn tiên quyết
        Map<Long, List<Long>> proposedPrerequisitesBySubjectId = buildProposedPrerequisiteGraph(
                subjectsById.keySet(), prerequisiteLinks, subjectId, requestedPrerequisiteIds);
        requireAcyclicPrerequisiteGraph(proposedPrerequisitesBySubjectId, subjectsById);

        return saveReplacementPrerequisiteLinks(subject, subjectsById, requestedPrerequisiteIds, prerequisiteLinks);
    }

    private Map<Long, Subject> lockPrerequisiteGraphSubjects() {
        // Lock lại đồ thị (lock toàn bộ rows) trước khi đọc - vấn đề đa luồng
        // ORDER BY id ASC để tránh deadlock khi nhiều transaction cùng khóa nhiều row theo thứ tự khác nhau
        List<Subject> subjects = subjectRepository.findAllByDeletedFalseOrderByIdAsc();

        // lôi hết subjects ra nhét vào một map gồm đi kèm với id của nó làm key để tiện truy vấn
        Map<Long, Subject> subjectsById = new LinkedHashMap<>();
        for (Subject subject : subjects) {
            subjectsById.put(subject.getId(), subject);
        }
        return subjectsById;
    }

    private void requireAcyclicPrerequisiteGraph(
            Map<Long, List<Long>> prerequisitesBySubjectId, Map<Long, Subject> subjectsById) {
        List<Long> cycleSubjectIds = SubjectPrerequisiteCyclePolicy.findFirstCycle(prerequisitesBySubjectId);
        if (!cycleSubjectIds.isEmpty()) {
            throw new PrerequisiteCycleException(cycleSubjectIds.stream()
                    .map(subjectsById::get)
                    .map(this::toSimpleResponse)
                    .toList());
        }
    }

    private Map<Long, List<Long>> buildProposedPrerequisiteGraph(
            Set<Long> subjectIds, List<SubjectPrerequisite> links, Long updatedSubjectId, Set<Long> requestedIds) {

        // B1: tạo graph rỗng. Mỗi môn học là một đỉnh, danh sách kề ban đầu rỗng
        Map<Long, List<Long>> graph = new LinkedHashMap<>();
        for (Long subjectId : subjectIds) {
            graph.put(subjectId, new ArrayList<>());
        }

        // B2: từ DB record, thêm cạnh cho graph. Với mỗi liên kết còn sống, thêm cạnh "môn --> môn tiên quyết của nó"
        for (SubjectPrerequisite link : links) {
            Long subjectId = link.getSubject().getId(); // lấy subject lên
            Long prerequisiteId = link.getPrerequisiteSubject().getId(); // lấy prerequisite của subject đó
            if (!link.isDeleted() && subjectIds.contains(subjectId) && subjectIds.contains(prerequisiteId)) {
                // bản ghi tiên quyết, subject và prerequisiteSubject phải active
                // NOTE: Điều kiện ở đây kiểm tra xóa mềm. Môn INACTIVE chưa xóa vẫn tham gia đồ thị.
                graph.get(subjectId).add(prerequisiteId);
            }
        }

        // B3: ghi đè cạnh của môn cần lập tiên quyết bằng danh sách môn tiên quyết từ request
        graph.put(updatedSubjectId, new ArrayList<>(requestedIds));
        return graph;
    }

    @Transactional(readOnly = true)
    public PageResponse<SubjectResponse> searchSubjects(SubjectSearchRequest request) {
        requireValidSubjectRequest(request);
        // query phân trang theo tiêu chí với specification
        PageRequest pageable = PageRequest.of(request.getPage(), request.getSize(), Sort.by("id"));
        Page<Subject> subjects =
                subjectRepository.findAll(SubjectSpecification.matchesSubjectSearch(request), pageable);

        // đổi sang response
        List<SubjectResponse> responses = loadSubjectResponses(subjects.getContent());
        return PageMapper.toPageResponse(new PageImpl<>(responses, pageable, subjects.getTotalElements()));
    }

    @Transactional(readOnly = true)
    public SubjectResponse requireSubjectById(Long subjectId) {
        Subject subject = subjectRepository
                .findByIdAndDeletedFalse(subjectId)
                .orElseThrow(() -> new SubjectException(ErrorCode.SUBJECT_NOT_FOUND));

        return loadSubjectResponse(subject);
    }

    private Subject lockSubjectForRemoval(Long subjectId, SubjectActionRequest request) {
        requireValidSubjectRequest(request);

        // lôi subject lên
        Subject subject = lockSubjectById(subjectId);

        if (teachingAssignments.hasUnfinishedScheduledClassesForSubject(subjectId))
            throw new SubjectException(ErrorCode.SUBJECT_SCHEDULE_IN_USE);

        // lấy danh sách các môn các môn cần môn vừa lôi lên làm tiên quyết
        List<SubjectSimpleResponse> dependents = findActiveSubjectDependents(subjectId);

        // nhả lỗi nếu có môn phụ thuộc (không cho deactivate subject vừa lôi lên)
        if (!dependents.isEmpty()) {
            throw new SubjectHasDependentsException(dependents);
        }

        return subject;
    }

    private Subject lockSubjectById(Long subjectId) {
        return subjectRepository
                .findForUpdateById(subjectId)
                .orElseThrow(() -> new SubjectException(ErrorCode.SUBJECT_NOT_FOUND));
    }

    private List<SubjectSimpleResponse> findActiveSubjectDependents(Long subjectId) {
        return subjectPrerequisiteRepository
                .findAllByPrerequisiteSubject_IdInAndDeletedFalse(List.of(subjectId))
                .stream()
                .filter(link -> !link.isDeleted())
                .map(SubjectPrerequisite::getSubject)
                .filter(dependent -> !dependent.isDeleted() && dependent.getStatus() == SubjectStatus.ACTIVE)
                .distinct()
                .sorted(Comparator.comparing(Subject::getId))
                .map(this::toSimpleResponse)
                .toList();
    }

    private void requireValidSubjectRequest(Object request) {
        if (request == null) {
            throw new SubjectException(ErrorCode.VALIDATION_ERROR);
        }
        var violations = requestValidator.validate(request);
        if (request instanceof SubjectActionRequest
                && violations.stream()
                        .anyMatch(violation ->
                                violation.getPropertyPath().toString().equals(SubjectActionRequest.CONFIRMED_FIELD))) {
            throw new SubjectException(ErrorCode.SUBJECT_ACTION_NOT_CONFIRMED);
        }
        if (!violations.isEmpty()) {
            throw new SubjectException(ErrorCode.VALIDATION_ERROR);
        }
    }

    private SubjectResponse loadSubjectResponse(Subject subject) {
        return loadSubjectResponses(List.of(subject)).getFirst();
    }

    private List<SubjectResponse> loadSubjectResponses(List<Subject> subjects) {

        if (subjects.isEmpty()) {
            return List.of();
        }

        // lấy các id trong list subjects
        List<Long> subjectIds = subjects.stream().map(Subject::getId).toList();

        // từ subject_ids, lấy các môn là tiên quyết của môn khác, gom theo ID subject
        // "môn này cần học trước những môn nào ?"
        // key = subject_id, value = các môn làm tiên quyết của key
        Map<Long, List<SubjectPrerequisite>> prerequisitesBySubject =
                subjectPrerequisiteRepository.findAllBySubject_IdInAndDeletedFalse(subjectIds).stream()
                        .collect(Collectors.groupingBy(link -> link.getSubject().getId()));

        // từ subject_ids, lấy các môn được môn được môn khác yêu cầu làm tiên quyết, gom theo ID prerequisiteSubject
        // “môn này là tiên quyết của những môn nào ?”
        // key = prerequisite_subject_id, value = các môn cần key làm tiên quyết cho nó
        Map<Long, List<SubjectPrerequisite>> requiredBySubject =
                subjectPrerequisiteRepository.findAllByPrerequisiteSubject_IdInAndDeletedFalse(subjectIds).stream()
                        .collect(Collectors.groupingBy(
                                link -> link.getPrerequisiteSubject().getId()));

        return subjects.stream()
                .map(subject -> buildSubjectResponseFromLinks(
                        subject,
                        prerequisitesBySubject.getOrDefault(subject.getId(), List.of()),
                        requiredBySubject.getOrDefault(subject.getId(), List.of())))
                .toList();
    }

    private SubjectResponse buildSubjectResponseFromLinks(
            Subject subject, List<SubjectPrerequisite> prerequisiteLinks, List<SubjectPrerequisite> dependentLinks) {

        // convert sang response cho danh sách môn tiên quyết của môn hiện tại
        List<SubjectSimpleResponse> prerequisites = prerequisiteLinks.stream()
                .filter(prerequisite -> !prerequisite.isDeleted())
                .map(SubjectPrerequisite::getPrerequisiteSubject)
                .filter(prerequisite -> !prerequisite.isDeleted())
                .distinct()
                .sorted(Comparator.comparing(Subject::getId))
                .map(this::toSimpleResponse)
                .toList();

        // convert sang response cho danh sách môn là cần môn hiện tại làm tiên quyết
        List<SubjectSimpleResponse> requiredBy = dependentLinks.stream()
                .filter(prerequisite -> !prerequisite.isDeleted())
                .map(SubjectPrerequisite::getSubject)
                .filter(dependent -> !dependent.isDeleted())
                .distinct()
                .sorted(Comparator.comparing(Subject::getId))
                .map(this::toSimpleResponse)
                .toList();

        return buildSubjectResponse(subject, prerequisites, requiredBy);
    }

    private SubjectResponse buildSubjectResponse(
            Subject subject, List<SubjectSimpleResponse> prerequisites, List<SubjectSimpleResponse> requiredBy) {
        return SubjectResponse.builder()
                .id(subject.getId())
                .subjectCode(subject.getSubjectCode())
                .subjectName(subject.getSubjectName())
                .credits(subject.getCredits())
                .totalTeachingPeriods(subject.getTotalTeachingPeriods())
                .description(subject.getDescription())
                .status(subject.getStatus())
                .prerequisites(prerequisites)
                .requiredBy(requiredBy)
                .build();
    }

    private SubjectSimpleResponse toSimpleResponse(Subject subject) {
        return SubjectSimpleResponse.builder()
                .id(subject.getId())
                .subjectCode(subject.getSubjectCode())
                .subjectName(subject.getSubjectName())
                .credits(subject.getCredits())
                .totalTeachingPeriods(subject.getTotalTeachingPeriods())
                .build();
    }

    private Subject requireSubjectInGraph(Long subjectId, Map<Long, Subject> subjectsById) {
        Subject subject = subjectsById.get(subjectId);
        if (subject == null) {
            throw new SubjectException(ErrorCode.SUBJECT_NOT_FOUND);
        }
        return subject;
    }

    private Set<Long> requirePrerequisiteSubjectIds(
            Long subjectId, List<Long> prerequisiteSubjectIds, Map<Long, Subject> subjectsById) {
        // lôi các môn tiên quyết cần lập do request gửi về ra
        Set<Long> requestedPrerequisiteIds = new LinkedHashSet<>(prerequisiteSubjectIds);

        // checking các môn tiên quyết cần lập
        if (requestedPrerequisiteIds.contains(subjectId)) {
            // không cho phép 1 môn làm tiên quyết của chính mình
            throw new SubjectException(ErrorCode.PREREQUISITE_SELF_REFERENCE);
        }
        for (Long prerequisiteId : requestedPrerequisiteIds) {
            Subject prerequisite = requireSubjectInGraph(prerequisiteId, subjectsById);
            if (prerequisite.getStatus() != SubjectStatus.ACTIVE) {
                throw new SubjectException(ErrorCode.PREREQUISITE_NOT_ACTIVE);
            }
        }

        return requestedPrerequisiteIds;
    }

    private SubjectResponse saveReplacementPrerequisiteLinks(
            Subject subject, Map<Long, Subject> subjectsById, Set<Long> requestedIds, List<SubjectPrerequisite> links) {
        // Sửa Entity sau khi toàn bộ danh sách và đồ thị đã hợp lệ.
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        Set<Long> keptIds = new HashSet<>(); // các môn tiên quyết đã có liên kết hợp lệ sau khi xử lý
        List<SubjectPrerequisite> removedLinks =
                markObsoletePrerequisiteLinks(subject.getId(), links, requestedIds, keptIds, now);
        List<SubjectPrerequisite> addedLinks =
                buildMissingPrerequisiteLinks(subject, subjectsById, requestedIds, keptIds, now);
        List<SubjectPrerequisite> changedLinks = new ArrayList<>(removedLinks); // tất cả liên kết cần ghi xuống DB
        changedLinks.addAll(addedLinks);
        // các môn các liên kết mới thêm, phục vụ log
        List<String> addedPrerequisiteCodes = addedLinks.stream()
                .map(link -> link.getPrerequisiteSubject().getSubjectCode())
                .toList();
        // các môn của các liên kết bị gỡ, phục vụ log
        List<String> removedPrerequisiteNames = removedLinks.stream()
                .map(link -> link.getPrerequisiteSubject().getSubjectName())
                .toList();

        // ghi xuống DB
        subject.setUpdatedAt(now);
        subjectPrerequisiteRepository.saveAll(changedLinks);
        Subject savedSubject = subjectRepository.save(subject);
        log.info(
                "Lưu tiên quyết: subjectId={}, added={}, removed={}, requested={}",
                subject.getId(),
                addedPrerequisiteCodes,
                removedPrerequisiteNames,
                requestedIds);

        return loadSubjectResponse(savedSubject);
    }

    private List<SubjectPrerequisite> markObsoletePrerequisiteLinks(
            Long subjectId,
            List<SubjectPrerequisite> links,
            Set<Long> requestedIds,
            Set<Long> keptIds,
            LocalDateTime now) {
        List<SubjectPrerequisite> removedLinks = new ArrayList<>();
        // loop xử lý "liên kết cũ nào bị gỡ (xóa mềm) và liên kết nào được giữ"
        for (SubjectPrerequisite link : links) {
            // bỏ qua bản ghi bị xóa mềm và bản ghi không phải môn cần thiết lập tiên quyết
            if (link.isDeleted() || !link.getSubject().getId().equals(subjectId)) {
                continue;
            }

            // Lấy ID của môn tiên quyết mà liên kết cũ này đang trỏ tới
            Long prerequisiteId = link.getPrerequisiteSubject().getId();

            // môn tiên quyết này không còn nằm trong request, tức client muốn gỡ nó
            // ID đã có sẵn trong keptIds chưa, tức liên kết này là bản trùng, bị gỡ.
            if (!requestedIds.contains(prerequisiteId) || !keptIds.add(prerequisiteId)) {
                link.setDeleted(true);
                link.setUpdatedAt(now);
                removedLinks.add(link);
            }
        }
        return removedLinks;
    }

    private List<SubjectPrerequisite> buildMissingPrerequisiteLinks(
            Subject subject,
            Map<Long, Subject> subjectsById,
            Set<Long> requestedIds,
            Set<Long> keptIds,
            LocalDateTime now) {
        List<SubjectPrerequisite> addedLinks = new ArrayList<>();
        // loop xử lý: "thêm liên kết mới, chưa có thì tạo mới, có rồi thì bỏ qua"
        for (Long prerequisiteId : requestedIds) {

            // keptIds.add trả về false khi ID đã có trong keptIds
            if (!keptIds.add(prerequisiteId)) {
                continue;
            }

            // thêm mới liên kết
            Subject prerequisite = subjectsById.get(prerequisiteId);
            SubjectPrerequisite link = SubjectPrerequisite.builder()
                    .subject(subject)
                    .prerequisiteSubject(prerequisite)
                    .build();
            link.setCreatedAt(now);
            link.setUpdatedAt(now);

            // lưu lại
            addedLinks.add(link);
        }
        return addedLinks;
    }
}
