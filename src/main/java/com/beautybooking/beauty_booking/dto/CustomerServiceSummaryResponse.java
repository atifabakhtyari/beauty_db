package com.beautybooking.beauty_booking.dto;

import com.beautybooking.beauty_booking.entity.ProviderType;

import java.math.BigDecimal;

public record CustomerServiceSummaryResponse(
        Long serviceId,
        String serviceName,
        BigDecimal price,
        Integer durationMinutes,
        String categoryId,
        String categoryName,
        Long audienceId,
        String audienceName,
        Long providerId,
        String providerName,
        ProviderType providerType,
        String city,
        String neighborhood,
        String coverImageUrl,
        BigDecimal averageRating
) {
}
