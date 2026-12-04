package com.beautybooking.beauty_booking.dto;

import com.beautybooking.beauty_booking.entity.ProviderType;

import java.math.BigDecimal;

public record FeaturedProviderResponse(
        Long providerId,
        String providerName,
        ProviderType providerType,
        String city,
        String neighborhood,
        String coverImageUrl,
        BigDecimal averageRating,
        long bookingCount
) {
}
