package com.beautybooking.beauty_booking.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public record AvailabilityRequest(

        @NotEmpty(message = "انتخاب حداقل یک خدمت الزامی است")
        @Size(max = 10, message = "حداکثر 10 خدمت در هر نوبت قابل انتخاب است")
        List<@NotNull(message = "شناسه خدمت نامعتبر است") Long> serviceIds,

        @NotNull(message = "تاریخ موردنظر الزامی است")
        LocalDate date
) {
}
