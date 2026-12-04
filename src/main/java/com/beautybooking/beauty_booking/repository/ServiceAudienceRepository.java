package com.beautybooking.beauty_booking.repository;

import com.beautybooking.beauty_booking.entity.ServiceAudience;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ServiceAudienceRepository
        extends JpaRepository<ServiceAudience, Long> {

    List<ServiceAudience> findAllByOrderByNameAsc();
}
