package com.beautybooking.beauty_booking.repository;

import com.beautybooking.beauty_booking.entity.AppointmentItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AppointmentItemRepository
        extends JpaRepository<AppointmentItem, Long> {

    List<AppointmentItem> findByAppointmentIdOrderByItemOrderAsc(
            Long appointmentId
    );
}
