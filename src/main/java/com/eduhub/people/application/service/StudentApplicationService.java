package com.eduhub.people.application.service;

import com.eduhub.curriculum.api.dto.response.MajorSimpleResponse;
import com.eduhub.curriculum.application.facade.CurriculumFacade;
import com.eduhub.people.api.dto.request.StudentSearchRequest;
import com.eduhub.people.api.dto.response.StudentResponse;
import com.eduhub.people.api.mapper.StudentResponseMapper;
import com.eduhub.people.application.exception.ProfileSearchException;
import com.eduhub.people.application.exception.StudentProfileException;
import com.eduhub.people.application.specification.StudentSpecification;
import com.eduhub.people.domain.enums.StudentActivityStatus;
import com.eduhub.people.domain.model.AdministrativeClass;
import com.eduhub.people.domain.model.Student;
import com.eduhub.people.domain.repository.StudentRepository;
import com.eduhub.shared.common.PageResponse;
import com.eduhub.shared.exception.ErrorCode;
import com.eduhub.shared.mapper.PageMapper;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StudentApplicationService {
    private final StudentRepository studentRepository;
    private final CurriculumFacade.ReferenceData curriculum;
    private final StudentResponseMapper studentResponseMapper;
    private final ProfileAccountEmailService profileAccountEmailService;

    public PageResponse<StudentResponse> search(StudentSearchRequest request) {

        StudentActivityStatus activityStatus = validateSearchRequest(request);

        var students = studentRepository.findAll(
                StudentSpecification.fromRequest(request, activityStatus),
                PageRequest.of(request.getPage(), request.getSize(), Sort.by("id")));

        var majorNamesById = majorNames(students.getContent());
        var accountEmailsByUserId = profileAccountEmailService.findEmailsByUserIds(
                students.getContent().stream().map(Student::getUserId).toList());

        return PageMapper.toPageResponse(
                students.map(student -> toResponse(student, majorNamesById, accountEmailsByUserId)));
    }

    public StudentResponse findById(Long id) {
        return studentRepository
                .findByIdAndDeletedFalse(id)
                .map(this::toResponse)
                .orElseThrow(() -> new StudentProfileException(ErrorCode.STUDENT_NOT_FOUND));
    }

    private StudentActivityStatus validateSearchRequest(StudentSearchRequest request) {
        if (request.getPage() < 0 || request.getSize() < 1) {
            throw new ProfileSearchException();
        }
        if (request.getActivityStatus() != null && !request.getActivityStatus().isBlank()) {
            try {
                return StudentActivityStatus.valueOf(request.getActivityStatus());
            } catch (IllegalArgumentException exception) {
                throw new ProfileSearchException();
            }
        }
        return null;
    }

    private Map<Long, String> majorNames(List<Student> students) {
        var ids = students.stream()
                .map(Student::getAdministrativeClass)
                .filter(Objects::nonNull)
                .map(AdministrativeClass::getMajorId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (ids.isEmpty()) return Map.of();
        return curriculum.findMajorsByIds(ids).stream()
                .collect(Collectors.toMap(MajorSimpleResponse::id, MajorSimpleResponse::majorName));
    }

    private StudentResponse toResponse(Student student) {
        return toResponse(
                student,
                majorNames(List.of(student)),
                profileAccountEmailService.findEmailsByUserIds(Collections.singletonList(student.getUserId())));
    }

    private StudentResponse toResponse(
            Student student, Map<Long, String> majorNames, Map<Long, String> accountEmailsByUserId) {
        String accountEmail = student.getUserId() == null ? null : accountEmailsByUserId.get(student.getUserId());
        return studentResponseMapper.toStudentResponse(student, majorNames, accountEmail);
    }
}
