package com.beautybooking.beauty_booking.repository;

import com.beautybooking.beauty_booking.entity.ProviderScheduleException;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Optional;

public interface ProviderScheduleExceptionRepository
        extends JpaRepository<ProviderScheduleException, Long> {

    Optional<ProviderScheduleException>
    findByProviderIdAndExceptionDate(
            Long providerId,
            LocalDate exceptionDate
    );
}
