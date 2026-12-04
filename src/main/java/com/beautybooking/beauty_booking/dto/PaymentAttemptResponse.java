package com.beautybooking.beauty_booking.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record PaymentAttemptResponse(
        Long paymentId,
        Long bookingId,
        String bookingStatus,
        String paymentStatus,
        BigDecimal amount,
        String currency,
        String gatewayName,
        String reference,
        OffsetDateTime paidAt,
        boolean bookingConfirmed
) {
}
