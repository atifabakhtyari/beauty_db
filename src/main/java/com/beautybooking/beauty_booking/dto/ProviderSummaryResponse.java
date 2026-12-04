package com.beautybooking.beauty_booking.dto;

import com.beautybooking.beauty_booking.entity.ProviderType;

import java.math.BigDecimal;

public record ProviderSummaryResponse(
        Long providerId,
        String providerName,
        ProviderType providerType,
        String city,
        String neighborhood,
        String address,
        String contactPhone,
        String introduction,
        String instagramUrl,
        String coverImageUrl,
        BigDecimal averageRating
) {
}
