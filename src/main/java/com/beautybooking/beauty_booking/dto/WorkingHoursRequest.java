package com.beautybooking.beauty_booking.dto;

import jakarta.validation.constraints.NotNull;

import java.time.DayOfWeek;
import java.time.LocalTime;

public record WorkingHoursRequest(

        @NotNull(message = "روز هفته الزامی است")
        DayOfWeek dayOfWeek,

        @NotNull(message = "ساعت شروع الزامی است")
        LocalTime startTime,

        @NotNull(message = "ساعت پایان الزامی است")
        LocalTime endTime
) {
}
