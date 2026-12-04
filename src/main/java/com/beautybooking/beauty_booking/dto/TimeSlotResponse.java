package com.beautybooking.beauty_booking.dto;

import java.time.OffsetDateTime;

public record TimeSlotResponse(
        OffsetDateTime startAt,
        OffsetDateTime endAt
) {
}
