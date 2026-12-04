package com.beautybooking.beauty_booking.dto;

import java.math.BigDecimal;

public record BookingItemResponse(
        Long serviceId,
        String serviceName,
        String categoryName,
        BigDecimal price,
        Integer durationMinutes
) {
}
