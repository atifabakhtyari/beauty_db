package com.beautybooking.beauty_booking.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public record BookingQuoteResponse(
        Long bookingId,
        String status,
        Long providerId,
        String providerName,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        int totalDurationMinutes,
        BigDecimal totalAmount,
        String currency,
        OffsetDateTime expiresAt,
        List<BookingItemResponse> items
) {
}
