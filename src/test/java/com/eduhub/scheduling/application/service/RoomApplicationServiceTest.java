package com.eduhub.scheduling.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.eduhub.scheduling.api.dto.request.ChangeRoomStatusRequest;
import com.eduhub.scheduling.api.dto.request.CreateRoomRequest;
import com.eduhub.scheduling.api.dto.request.RoomSearchRequest;
import com.eduhub.scheduling.api.dto.request.UpdateRoomRequest;
import com.eduhub.scheduling.api.dto.response.RoomResponse;
import com.eduhub.scheduling.application.exception.RoomConflictException;
import com.eduhub.scheduling.application.validation.SchedulingRequestValidator;
import com.eduhub.scheduling.domain.enums.RoomStatus;
import com.eduhub.scheduling.domain.model.ClassSchedule;
import com.eduhub.scheduling.domain.model.ModuleClass;
import com.eduhub.scheduling.domain.model.Room;
import com.eduhub.scheduling.domain.model.Semester;
import com.eduhub.scheduling.domain.repository.ClassScheduleRepository;
import com.eduhub.scheduling.domain.repository.RoomRepository;
import com.eduhub.shared.config.TimeConfig;
import com.eduhub.shared.exception.BaseException;
import com.eduhub.shared.exception.ErrorCode;
import jakarta.validation.Validation;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

@ExtendWith(MockitoExtension.class)
class RoomApplicationServiceTest {
    private static final SchedulingRequestValidator REQUEST_VALIDATOR = new SchedulingRequestValidator(
            Validation.buildDefaultValidatorFactory().getValidator());

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2026-08-31T17:30:00Z"),
            new TimeConfig().applicationClock().getZone());

    @Mock
    private RoomRepository repository;

    @Mock
    private ClassScheduleRepository schedules;

    private RoomApplicationService service;

    @BeforeEach
    void setUp() {
        service = new RoomApplicationService(repository, schedules, CLOCK, REQUEST_VALIDATOR);
    }

    @Test
    void createsNormalizedActiveRoomWithCapacityIndependentOfClassLimit() {
        var request = createRequest();

        request.setBuildingCode(" ta1 ");
        request.setRoomNumber(" 102 ");
        request.setCapacity(120);
        when(repository.saveAndFlush(any(Room.class))).thenAnswer(invocation -> {
            Room room = invocation.getArgument(0);
            room.setId(1L);
            assertThat(room.isDeleted()).isFalse();
            assertThat(room.getCreatedAt()).isEqualTo(LocalDateTime.parse("2026-08-31T17:30:00"));
            assertThat(room.getUpdatedAt()).isEqualTo(room.getCreatedAt());
            return room;
        });

        var result = service.createRoom(request);

        assertThat(result.getId()).isEqualTo(1L);
        assertThat(result.getRoomCode()).isEqualTo("CS1-TA1-102");
        assertThat(result.getBuildingCode()).isEqualTo("TA1");
        assertThat(result.getRoomNumber()).isEqualTo("102");
        assertThat(result.getCapacity()).isEqualTo(120);
        assertThat(result.getStatus()).isEqualTo(RoomStatus.ACTIVE);
    }

    @Test
    void rejectsCodeReservedByAnyRoomIncludingSoftDeleted() {
        when(repository.existsByRoomCode("CS1-TA1-102")).thenReturn(true);

        assertError(() -> service.createRoom(createRequest()), ErrorCode.DUPLICATE_ROOM_CODE);

        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsReservedPhysicalLocation() {
        when(repository.existsByCampusAndBuildingCodeAndRoomNumber("CS1", "TA1", "102"))
                .thenReturn(true);

        assertError(() -> service.createRoom(createRequest()), ErrorCode.DUPLICATE_ROOM_LOCATION);

        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsNonPositiveCapacityAndBlankIdentifiers() {
        var request = createRequest();
        request.setCapacity(0);
        assertError(() -> service.createRoom(request), ErrorCode.VALIDATION_ERROR);
        request.setCapacity(80);
        request.setCampus("   ");
        assertError(() -> service.createRoom(request), ErrorCode.VALIDATION_ERROR);
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void returnsInactiveRoomDetails() {
        var room = room();
        room.setStatus(RoomStatus.INACTIVE);
        when(repository.findByIdAndDeletedFalse(1L)).thenReturn(Optional.of(room));

        assertThat(service.findRoomById(1L).getStatus()).isEqualTo(RoomStatus.INACTIVE);
    }

    @Test
    void missingOrHiddenRoomReturns404ForReadAndAllMutations() {
        assertError(() -> service.findRoomById(99L), ErrorCode.ROOM_NOT_FOUND);
        assertError(() -> service.updateRoom(99L, updateRequest()), ErrorCode.ROOM_NOT_FOUND);
        assertError(() -> service.changeRoomStatus(99L, statusRequest(RoomStatus.INACTIVE)), ErrorCode.ROOM_NOT_FOUND);
        assertError(() -> service.deleteRoom(99L), ErrorCode.ROOM_NOT_FOUND);
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void updatePreservesIdStatusAndCreationTimeAndExcludesItselfFromUniqueChecks() {
        var room = room();
        room.setStatus(RoomStatus.INACTIVE);
        var createdAt = java.time.LocalDateTime.parse("2026-01-01T00:00:00");
        room.setCreatedAt(createdAt);
        when(repository.findForUpdateByIdAndDeletedFalse(1L)).thenReturn(Optional.of(room));
        when(repository.saveAndFlush(room)).thenReturn(room);
        var request = updateRequest();

        request.setCapacity(100);

        var result = service.updateRoom(1L, request);

        assertThat(result.getId()).isEqualTo(1L);
        assertThat(result.getRoomCode()).isEqualTo("CS1-TA1-102");
        assertThat(result.getCapacity()).isEqualTo(100);
        assertThat(result.getStatus()).isEqualTo(RoomStatus.INACTIVE);
        assertThat(room.getCreatedAt()).isEqualTo(createdAt);
        verify(repository).existsByRoomCodeAndIdNot("CS1-TA1-102", 1L);
        verify(repository).existsByCampusAndBuildingCodeAndRoomNumberAndIdNot("CS1", "TA1", "102", 1L);
    }

    @ParameterizedTest
    @EnumSource(
            value = ErrorCode.class,
            names = {"DUPLICATE_ROOM_CODE", "DUPLICATE_ROOM_LOCATION"})
    void rejectedUpdateDoesNotPartiallyChangeEntity(ErrorCode error) {
        var room = room();
        when(repository.findForUpdateByIdAndDeletedFalse(1L)).thenReturn(Optional.of(room));
        var request = updateRequest();

        request.setBuildingCode("TB2");
        request.setRoomNumber("202");
        if (error == ErrorCode.DUPLICATE_ROOM_CODE) {
            when(repository.existsByRoomCodeAndIdNot("CS1-TB2-202", 1L)).thenReturn(true);
        } else {
            when(repository.existsByCampusAndBuildingCodeAndRoomNumberAndIdNot("CS1", "TB2", "202", 1L))
                    .thenReturn(true);
        }

        assertError(() -> service.updateRoom(1L, request), error);

        assertThat(room.getRoomCode()).isEqualTo("102-TA1");
        assertThat(room.getBuildingCode()).isEqualTo("TA1");
        assertThat(room.getRoomNumber()).isEqualTo("102");
        verify(repository, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @EnumSource(RoomStatus.class)
    void supportsDeactivationAndReactivation(RoomStatus target) {
        var room = room();
        room.setStatus(target == RoomStatus.ACTIVE ? RoomStatus.INACTIVE : RoomStatus.ACTIVE);
        when(repository.findForUpdateByIdAndDeletedFalse(1L)).thenReturn(Optional.of(room));
        when(repository.saveAndFlush(room)).thenReturn(room);

        assertThat(service.changeRoomStatus(1L, statusRequest(target)).getStatus())
                .isEqualTo(target);
        assertThat(room.isDeleted()).isFalse();
        assertThat(room.getUpdatedAt()).isNotNull();
    }

    @Test
    void repeatedStatusChangeIsIdempotent() {
        when(repository.findForUpdateByIdAndDeletedFalse(1L)).thenReturn(Optional.of(room()));

        assertThat(service.changeRoomStatus(1L, statusRequest(RoomStatus.ACTIVE))
                        .getStatus())
                .isEqualTo(RoomStatus.ACTIVE);

        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void deletesSoftlyWithoutReleasingCodeOrLocation() {
        var room = room();
        when(repository.findForUpdateByIdAndDeletedFalse(1L)).thenReturn(Optional.of(room));

        service.deleteRoom(1L);

        assertThat(room.isDeleted()).isTrue();
        assertThat(room.getRoomCode()).isEqualTo("102-TA1");
        assertThat(room.getBuildingCode()).isEqualTo("TA1");
        assertThat(room.getRoomNumber()).isEqualTo("102");
        verify(repository).saveAndFlush(room);
        verify(repository, never()).delete(any(Room.class));
        verify(repository, never()).deleteById(any());
    }

    @Test
    void searchMapsPaginatedRoomsWithoutExposingEntity() {
        var request = new RoomSearchRequest();
        request.setPage(1);
        request.setSize(5);
        var pageable = PageRequest.of(1, 5, Sort.by("campus", "buildingCode", "roomNumber", "id"));
        when(repository.findAll(org.mockito.ArgumentMatchers.<Specification<Room>>any(), eq(pageable)))
                .thenReturn(new PageImpl<>(List.of(room()), pageable, 6));

        var result = service.searchRooms(request);

        assertThat(result.getPageNumber()).isEqualTo(1);
        assertThat(result.getTotalElements()).isEqualTo(6);
        assertThat(result.getContent()).extracting(RoomResponse::getRoomCode).containsExactly("102-TA1");
    }

    @Test
    void a2RejectsDeactivationAndDeletionAndDeduplicatesClassesAcrossScheduleRows() {
        var room = room();
        var moduleClass = scheduledClass(20L, 60);
        when(repository.findForUpdateByIdAndDeletedFalse(1L)).thenReturn(Optional.of(room));
        when(schedules.findAll(org.mockito.ArgumentMatchers.<Specification<ClassSchedule>>any(), any(Sort.class)))
                .thenReturn(List.of(
                        ClassSchedule.builder().moduleClass(moduleClass).build(),
                        ClassSchedule.builder().moduleClass(moduleClass).build()));

        for (Runnable action : List.<Runnable>of(
                () -> service.changeRoomStatus(1L, statusRequest(RoomStatus.INACTIVE)), () -> service.deleteRoom(1L))) {
            assertThatThrownBy(action::run).isInstanceOfSatisfying(RoomConflictException.class, exception -> {
                assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.ROOM_IN_USE);
                assertThat(exception.getErrors()).singleElement().satisfies(error -> {
                    assertThat(error.getField()).isEqualTo("moduleClasses[20]");
                    assertThat(error.getMessage()).contains("MC_TEST_20", "60");
                });
            });
        }
        assertThat(room.getStatus()).isEqualTo(RoomStatus.ACTIVE);
        assertThat(room.isDeleted()).isFalse();
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void a3ComparesAgainstClassMaximumCapacityInsteadOfCurrentEnrollment() {
        var room = room();
        when(repository.findForUpdateByIdAndDeletedFalse(1L)).thenReturn(Optional.of(room));
        when(schedules.findAll(org.mockito.ArgumentMatchers.<Specification<ClassSchedule>>any(), any(Sort.class)))
                .thenReturn(List.of(
                        ClassSchedule.builder()
                                .moduleClass(scheduledClass(20L, 60))
                                .build(),
                        ClassSchedule.builder()
                                .moduleClass(scheduledClass(21L, 30))
                                .build()));
        var update = updateRequest();
        update.setCapacity(50);
        assertThatThrownBy(() -> service.updateRoom(1L, update))
                .isInstanceOfSatisfying(RoomConflictException.class, exception -> {
                    assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.ROOM_CAPACITY_BELOW_CLASS);
                    assertThat(exception.getErrors()).singleElement().satisfies(error -> assertThat(error.getMessage())
                            .contains("MC_TEST_20"));
                });
        assertThat(room.getCapacity()).isEqualTo(80);
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void allowsReductionToTheExactClassMaximum() {
        var room = room();
        when(repository.findForUpdateByIdAndDeletedFalse(1L)).thenReturn(Optional.of(room));
        when(schedules.findAll(org.mockito.ArgumentMatchers.<Specification<ClassSchedule>>any(), any(Sort.class)))
                .thenReturn(List.of(ClassSchedule.builder()
                        .moduleClass(scheduledClass(20L, 60))
                        .build()));
        when(repository.saveAndFlush(room)).thenReturn(room);
        var update = updateRequest();
        update.setCapacity(60);
        assertThat(service.updateRoom(1L, update).getCapacity()).isEqualTo(60);
    }

    @Test
    void generatesCodeFromRequiredLocationAndNormalizesCampus() {
        var request = createRequest();

        request.setRoomName("  Phòng học 102  ");
        request.setCampus(" cs1 ");
        request.setRoomNumber("102");
        when(repository.saveAndFlush(any(Room.class))).thenAnswer(call -> {
            Room saved = call.getArgument(0);
            saved.setId(1L);
            return saved;
        });
        var result = service.createRoom(request);
        assertThat(result.getRoomCode()).isEqualTo("CS1-TA1-102");
        assertThat(result.getRoomName()).isEqualTo("Phòng học 102");
        assertThat(result.getCampus()).isEqualTo("CS1");
        assertThat(result.getRoomNumber()).isEqualTo("102");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"TA-1", "TA_1", "TA 1", "TA!1", "TA/1"})
    void rejectsInvalidLocationComponents(String buildingCode) {
        var request = createRequest();
        request.setBuildingCode(buildingCode);
        assertError(() -> service.createRoom(request), ErrorCode.INVALID_ROOM_CODE);
        org.mockito.Mockito.verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"102,TB2", "103,TA1"})
    void regeneratesCodeFromLocationOnCreateAndUpdate(String number, String building) {
        var create = createRequest();
        create.setRoomNumber(number);
        create.setBuildingCode(building);
        var update = updateRequest();
        update.setRoomNumber(number);
        update.setBuildingCode(building);
        when(repository.findForUpdateByIdAndDeletedFalse(1L)).thenReturn(Optional.of(room()));
        when(repository.saveAndFlush(any(Room.class))).thenAnswer(call -> call.getArgument(0));
        assertThat(service.createRoom(create).getRoomCode()).isEqualTo("CS1-" + building + "-" + number);
        var updated = service.updateRoom(1L, update);
        assertThat(updated.getRoomCode()).isEqualTo("CS1-" + building + "-" + number);
        assertThat(updated.getId()).isEqualTo(1L);
    }

    private ModuleClass scheduledClass(Long id, int maxCapacity) {
        var moduleClass = ModuleClass.builder()
                .moduleClassCode("MC_TEST_" + id)
                .maxCapacity(maxCapacity)
                .currentSize(0)
                .semester(Semester.builder()
                        .semesterName("Học kì 1 năm học 2026-2027")
                        .build())
                .build();
        moduleClass.setId(id);
        return moduleClass;
    }

    private CreateRoomRequest createRequest() {
        var request = new CreateRoomRequest();

        request.setRoomName("Phòng 102");
        request.setCampus("CS1");
        request.setBuildingCode("TA1");
        request.setRoomNumber("102");
        request.setCapacity(80);
        return request;
    }

    private UpdateRoomRequest updateRequest() {
        var request = new UpdateRoomRequest();

        request.setRoomName("Phòng 102");
        request.setCampus("CS1");
        request.setBuildingCode("TA1");
        request.setRoomNumber("102");
        request.setCapacity(80);
        return request;
    }

    private ChangeRoomStatusRequest statusRequest(RoomStatus status) {
        var request = new ChangeRoomStatusRequest();
        request.setStatus(status);
        return request;
    }

    private Room room() {
        var room = Room.builder()
                .roomCode("102-TA1")
                .roomName("Phòng 102")
                .buildingCode("TA1")
                .roomNumber("102")
                .capacity(80)
                .build();
        room.setId(1L);
        return room;
    }

    private void assertError(Runnable action, ErrorCode error) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(BaseException.class, exception -> assertThat(exception.getErrorCode())
                        .isEqualTo(error));
    }
}
