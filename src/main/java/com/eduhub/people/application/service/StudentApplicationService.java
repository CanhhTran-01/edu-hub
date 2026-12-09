package com.eduhub.people.application.service;

import com.eduhub.curriculum.api.dto.response.MajorSimpleResponse;
import com.eduhub.curriculum.application.facade.CurriculumFacade;
import com.eduhub.people.api.dto.request.StudentSearchRequest;
import com.eduhub.people.api.dto.response.StudentResponse;
import com.eduhub.people.api.mapper.StudentResponseMapper;
import com.eduhub.people.application.exception.StudentProfileException;
import com.eduhub.people.application.specification.StudentSpecification;
import com.eduhub.people.application.validation.PeopleRequestValidator;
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
    private final PeopleRequestValidator requestValidator;

    public PageResponse<StudentResponse> search(StudentSearchRequest request) {

        requestValidator.validateProfileSearchRequest(request);
        String activityStatusFilter = request.getActivityStatus();
        StudentActivityStatus activityStatus = activityStatusFilter == null || activityStatusFilter.isBlank()
                ? null
                : StudentActivityStatus.valueOf(activityStatusFilter);

        var students = studentRepository.findAll(
                StudentSpecification.fromRequest(request, activityStatus),
                PageRequest.of(request.getPage(), request.getSize(), Sort.by("id")));

        var majorNamesById = findMajorNamesForStudents(students.getContent());
        var accountEmailsByUserId = profileAccountEmailService.findEmailsByUserIds(
                students.getContent().stream().map(Student::getUserId).toList());

        return PageMapper.toPageResponse(
                students.map(student -> mapStudentResponse(student, majorNamesById, accountEmailsByUserId)));
    }

    public StudentResponse requireStudentProfile(Long studentId) {
        return studentRepository
                .findByIdAndDeletedFalse(studentId)
                .map(this::mapStudentResponse)
                .orElseThrow(() -> new StudentProfileException(ErrorCode.STUDENT_NOT_FOUND));
    }

    private Map<Long, String> findMajorNamesForStudents(List<Student> students) {
        var majorIds = students.stream()
                .map(Student::getAdministrativeClass)
                .filter(Objects::nonNull)
                .map(AdministrativeClass::getMajorId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (majorIds.isEmpty()) return Map.of();
        return curriculum.findMajorsByIds(majorIds).stream()
                .collect(Collectors.toMap(MajorSimpleResponse::id, MajorSimpleResponse::majorName));
    }

    private StudentResponse mapStudentResponse(Student student) {
        return mapStudentResponse(
                student,
                findMajorNamesForStudents(List.of(student)),
                profileAccountEmailService.findEmailsByUserIds(Collections.singletonList(student.getUserId())));
    }

    private StudentResponse mapStudentResponse(
            Student student, Map<Long, String> majorNamesById, Map<Long, String> accountEmailsByUserId) {
        String accountEmail = student.getUserId() == null ? null : accountEmailsByUserId.get(student.getUserId());
        return studentResponseMapper.toStudentResponse(student, majorNamesById, accountEmail);
    }
}
