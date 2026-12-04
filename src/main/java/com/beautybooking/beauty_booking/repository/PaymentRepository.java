package com.beautybooking.beauty_booking.repository;

import com.beautybooking.beauty_booking.entity.Payment;
import com.beautybooking.beauty_booking.entity.PaymentStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PaymentRepository
        extends JpaRepository<Payment, Long> {

    Optional<Payment> findFirstByAppointmentIdOrderByCreatedAtDesc(
            Long appointmentId
    );

    boolean existsByAppointmentIdAndStatus(
            Long appointmentId,
            PaymentStatus status
    );
}
