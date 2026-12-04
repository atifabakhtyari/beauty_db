package com.beautybooking.beauty_booking.dto;

import java.util.List;

public record CustomerDashboardResponse(
        List<ServiceCategoryResponse> categories,
        List<FeaturedProviderResponse> featuredProviders,
        List<UpcomingBookingResponse> upcomingBookings,
        CustomerBookingSummaryResponse summary
) {
}
