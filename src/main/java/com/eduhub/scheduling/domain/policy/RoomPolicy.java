package com.eduhub.scheduling.domain.policy;

import com.eduhub.scheduling.application.exception.RoomException;
import com.eduhub.shared.exception.ErrorCode;
import java.util.Locale;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class RoomPolicy {
    public static final String CODE_PATTERN = "[A-Z0-9]+-[A-Z0-9]+-[0-9]+";
    public static final String CODE_FORMAT_MESSAGE =
            "Mã phòng phải theo định dạng <cơ sở>-<tòa nhà>-<số phòng>, ví dụ CS1-TA1-102";

    private static final Pattern ROOM_CODE = Pattern.compile(CODE_PATTERN);

    public static NormalizedRoomDetails normalizeRoomDetails(
            String roomName, String campusCodeInput, String buildingCodeInput, String roomNumberInput, int capacity) {
        String roomNumber = roomNumberInput.trim();
        String buildingCode = buildingCodeInput.trim().toUpperCase(Locale.ROOT);
        // lấy mã tòa nhà
        String campusCode = campusCodeInput.trim().toUpperCase(Locale.ROOT);
        // BE ghép mã từ vị trí đã chuẩn hóa để cùng số phòng ở các cơ sở khác nhau có mã riêng.
        String roomCode = buildRoomCode(campusCode, buildingCode, roomNumber);
        String normalizedRoomName = roomName.trim();
        if (normalizedRoomName.isBlank()) throw new RoomException(ErrorCode.VALIDATION_ERROR);

        return new NormalizedRoomDetails(roomCode, normalizedRoomName, campusCode, buildingCode, roomNumber, capacity);
    }

    private static String buildRoomCode(String campus, String buildingCode, String roomNumber) {
        String code = campus + "-" + buildingCode + "-" + roomNumber;
        if (code.length() > 50 || !ROOM_CODE.matcher(code).matches())
            throw new RoomException(ErrorCode.INVALID_ROOM_CODE);
        return code;
    }

    public record NormalizedRoomDetails(
            String roomCode, String roomName, String campus, String buildingCode, String roomNumber, int capacity) {}
}
