package com.beautybooking.beauty_booking.service;

import com.beautybooking.beauty_booking.dto.CityResponse;
import com.beautybooking.beauty_booking.dto.ProvinceResponse;
import com.beautybooking.beauty_booking.dto.ServiceAudienceResponse;
import com.beautybooking.beauty_booking.dto.ServiceCategoryResponse;
import com.beautybooking.beauty_booking.exception.ResourceNotFoundException;
import com.beautybooking.beauty_booking.repository.CityRepository;
import com.beautybooking.beauty_booking.repository.ProvinceRepository;
import com.beautybooking.beauty_booking.repository.ServiceAudienceRepository;
import com.beautybooking.beauty_booking.repository.ServiceCategoryRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ReferenceDataService {

    private final ProvinceRepository provinceRepository;
    private final CityRepository cityRepository;
    private final ServiceCategoryRepository categoryRepository;
    private final ServiceAudienceRepository audienceRepository;

    public ReferenceDataService(
            ProvinceRepository provinceRepository,
            CityRepository cityRepository,
            ServiceCategoryRepository categoryRepository,
            ServiceAudienceRepository audienceRepository
    ) {
        this.provinceRepository = provinceRepository;
        this.cityRepository = cityRepository;
        this.categoryRepository = categoryRepository;
        this.audienceRepository = audienceRepository;
    }

    @Transactional(readOnly = true)
    public List<ProvinceResponse> getProvinces() {

        return provinceRepository.findAllByOrderByNameAsc()
                .stream()
                .map(province -> new ProvinceResponse(
                        province.getProvinceId(),
                        province.getName()
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CityResponse> getCities(Long provinceId) {

        if (!provinceRepository.existsById(provinceId)) {
            throw new ResourceNotFoundException(
                    "استان انتخاب‌شده وجود ندارد."
            );
        }

        return cityRepository.findByProvinceIdOrderByNameAsc(provinceId)
                .stream()
                .map(city -> new CityResponse(
                        city.getCityId(),
                        city.getProvinceId(),
                        city.getName()
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ServiceCategoryResponse> getServiceCategories() {

        return categoryRepository.findTop200ByOrderByNameAsc()
                .stream()
                .map(category -> new ServiceCategoryResponse(
                        category.getId(),
                        category.getName()
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ServiceAudienceResponse> getServiceAudiences() {

        return audienceRepository.findAllByOrderByNameAsc()
                .stream()
                .map(audience -> new ServiceAudienceResponse(
                        audience.getAudienceId(),
                        audience.getCode(),
                        audience.getName()
                ))
                .toList();
    }
}
