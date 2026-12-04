package com.beautybooking.beauty_booking.repository;

import com.beautybooking.beauty_booking.entity.Province;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ProvinceRepository
        extends JpaRepository<Province, Long> {

    List<Province> findAllByOrderByNameAsc();
}
