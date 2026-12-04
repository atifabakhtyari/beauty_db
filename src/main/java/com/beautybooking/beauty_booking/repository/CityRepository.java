package com.beautybooking.beauty_booking.repository;

import com.beautybooking.beauty_booking.entity.City;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CityRepository
        extends JpaRepository<City, Long> {

    List<City> findByProvinceIdOrderByNameAsc(Long provinceId);
}
