package com.beautybooking.beauty_booking.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record UpcomingBookingResponse(
        Long appointmentId,
        Long providerId,
        String providerName,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        BigDecimal totalPrice,
        String status,
        String paymentStatus
) {
}
