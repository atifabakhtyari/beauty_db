package com.beautybooking.beauty_booking.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.List;

public record CreateBookingQuoteRequest(

        @NotNull(message = "انتخاب ارائه‌دهنده الزامی است")
        Long providerId,

        @NotEmpty(message = "انتخاب حداقل یک خدمت الزامی است")
        @Size(max = 10, message = "حداکثر 10 خدمت در هر نوبت قابل انتخاب است")
        List<@NotNull(message = "شناسه خدمت نامعتبر است") Long> serviceIds,

        @NotNull(message = "زمان شروع نوبت الزامی است")
        OffsetDateTime startAt,

        @Size(max = 500, message = "یادداشت نباید بیشتر از 500 کاراکتر باشد")
        String customerNote
) {
}
