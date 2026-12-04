package com.beautybooking.beauty_booking.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record AvailabilityResponse(
        Long providerId,
        String providerName,
        LocalDate date,
        int totalDurationMinutes,
        BigDecimal totalPrice,
        List<TimeSlotResponse> slots
) {
}
