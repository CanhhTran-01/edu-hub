package com.eduhub.people.api.dto.response;

import java.util.List;

public record CreateLecturerResponse(
        LecturerDetailResponse lecturer, List<String> warnings, String notificationStatus, String notificationError) {}
