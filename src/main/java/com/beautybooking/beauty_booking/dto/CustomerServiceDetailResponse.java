package com.beautybooking.beauty_booking.dto;

import java.math.BigDecimal;
import java.util.List;

public record CustomerServiceDetailResponse(
        Long serviceId,
        String serviceName,
        String description,
        String imageUrl,
        BigDecimal price,
        Integer durationMinutes,
        String categoryId,
        String categoryName,
        Long audienceId,
        String audienceName,
        ProviderSummaryResponse provider,
        List<ServicePortfolioImageResponse> portfolioImages,
        List<ProviderImageResponse> galleryImages
) {
}
