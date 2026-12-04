package com.beautybooking.beauty_booking.controller;

import com.beautybooking.beauty_booking.dto.CityResponse;
import com.beautybooking.beauty_booking.dto.ProvinceResponse;
import com.beautybooking.beauty_booking.dto.ServiceAudienceResponse;
import com.beautybooking.beauty_booking.dto.ServiceCategoryResponse;
import com.beautybooking.beauty_booking.service.ReferenceDataService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/reference")
@Tag(name = "Reference Data",
        description = "Database-backed reference data used by search filters")
@PreAuthorize("hasRole('CUSTOMER')")
public class ReferenceDataController {

    private final ReferenceDataService referenceDataService;

    public ReferenceDataController(
            ReferenceDataService referenceDataService) {
        this.referenceDataService = referenceDataService;
    }

    @GetMapping("/provinces")
    @Operation(summary = "List provinces")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Provinces returned"),
            @ApiResponse(responseCode = "401",
                    description = "Authentication required"),
            @ApiResponse(responseCode = "403",
                    description = "Customer role required")
    })
    public List<ProvinceResponse> getProvinces() {
        return referenceDataService.getProvinces();
    }

    @GetMapping("/cities")
    @Operation(
            summary = "List cities of a province",
            description = "Returns only the cities that belong to the "
                    + "requested province."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Cities returned"),
            @ApiResponse(responseCode = "400",
                    description = "Missing or invalid provinceId"),
            @ApiResponse(responseCode = "401",
                    description = "Authentication required"),
            @ApiResponse(responseCode = "403",
                    description = "Customer role required"),
            @ApiResponse(responseCode = "404",
                    description = "Province not found")
    })
    public List<CityResponse> getCities(
            @Parameter(description = "Province id", required = true)
            @RequestParam Long provinceId
    ) {
        return referenceDataService.getCities(provinceId);
    }

    @GetMapping("/service-categories")
    @Operation(summary = "List service categories")
    @ApiResponses({
            @ApiResponse(responseCode = "200",
                    description = "Categories returned"),
            @ApiResponse(responseCode = "401",
                    description = "Authentication required"),
            @ApiResponse(responseCode = "403",
                    description = "Customer role required")
    })
    public List<ServiceCategoryResponse> getServiceCategories() {
        return referenceDataService.getServiceCategories();
    }

    @GetMapping("/service-audiences")
    @Operation(summary = "List service audiences")
    @ApiResponses({
            @ApiResponse(responseCode = "200",
                    description = "Audiences returned"),
            @ApiResponse(responseCode = "401",
                    description = "Authentication required"),
            @ApiResponse(responseCode = "403",
                    description = "Customer role required")
    })
    public List<ServiceAudienceResponse> getServiceAudiences() {
        return referenceDataService.getServiceAudiences();
    }
}
