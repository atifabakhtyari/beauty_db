package com.beautybooking.beauty_booking.repository;

import com.beautybooking.beauty_booking.entity.ProviderScheduleExceptionInterval;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ProviderScheduleExceptionIntervalRepository
        extends JpaRepository<ProviderScheduleExceptionInterval, Long> {

    List<ProviderScheduleExceptionInterval>
    findByExceptionIdOrderByStartTimeAsc(Long exceptionId);
}
