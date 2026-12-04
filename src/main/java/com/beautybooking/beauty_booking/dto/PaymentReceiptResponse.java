package com.beautybooking.beauty_booking.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record PaymentReceiptResponse(
        Long paymentId,
        String status,
        BigDecimal amount,
        String currency,
        String gatewayName,
        String reference,
        OffsetDateTime paidAt
) {
}
