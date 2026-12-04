package com.beautybooking.beauty_booking.dto;

public record CustomerBookingSummaryResponse(
        long totalBookings,
        long upcomingBookings,
        long completedBookings,
        long cancelledBookings
) {
}
