package com.beautybooking.beauty_booking.dto;

/**
 * Payment simulation request. The amount must never be supplied by the client;
 * it is always read from the stored booking.
 */
public record PaymentAttemptRequest(
        Boolean simulateFailure
) {
}
