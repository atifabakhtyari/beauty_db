
package com.beautybooking.beauty_booking.dto;

import java.time.OffsetDateTime;

public record ServicePortfolioImageResponse(
        Long portfolioId,
        Long serviceId,
        String imageUrl,
        String description,
        OffsetDateTime createdAt
) {
}
