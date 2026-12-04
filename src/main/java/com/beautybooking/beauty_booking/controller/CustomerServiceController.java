package com.beautybooking.beauty_booking.controller;

import com.beautybooking.beauty_booking.dto.CustomerServiceDetailResponse;
import com.beautybooking.beauty_booking.dto.CustomerServiceSummaryResponse;
import com.beautybooking.beauty_booking.dto.PageResponse;
import com.beautybooking.beauty_booking.service.CustomerCatalogService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/customer/services")
@Tag(name = "Customer Services",
        description = "Search and inspect bookable services")
@PreAuthorize("hasRole('CUSTOMER')")
public class CustomerServiceController {

    private final CustomerCatalogService catalogService;

    public CustomerServiceController(CustomerCatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping
    @Operation(
            summary = "Search bookable services",
            description = "Returns active services from approved, active "
                    + "providers. Supports keyword, provider, category, "
                    + "audience, province, city and price filters plus "
                    + "sorting and pagination."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Services returned"),
            @ApiResponse(responseCode = "400",
                    description = "Invalid pagination or filter value"),
            @ApiResponse(responseCode = "401",
                    description = "Authentication required"),
            @ApiResponse(responseCode = "403",
                    description = "Customer role required")
    })
    public PageResponse<CustomerServiceSummaryResponse> search(
            @Parameter(description = "Zero-based page number")
            @RequestParam(defaultValue = "0") Integer page,
            @Parameter(description = "Page size (1-50)")
            @RequestParam(defaultValue = "20") Integer size,
            @Parameter(description = "Service name keyword")
            @RequestParam(required = false) String keyword,
            @Parameter(description = "Provider name keyword")
            @RequestParam(required = false) String providerName,
            @Parameter(description = "Service category id")
            @RequestParam(required = false) String categoryId,
            @Parameter(description = "Service audience id")
            @RequestParam(required = false) Long audienceId,
            @Parameter(description = "Province id")
            @RequestParam(required = false) Long provinceId,
            @Parameter(description = "City id")
            @RequestParam(required = false) Long cityId,
            @Parameter(description = "Minimum price")
            @RequestParam(required = false) Long minPrice,
            @Parameter(description = "Maximum price")
            @RequestParam(required = false) Long maxPrice,
            @Parameter(description = "newest | price_asc | price_desc | rating_desc")
            @RequestParam(required = false) String sort
    ) {
        return catalogService.search(
                page,
                size,
                keyword,
                providerName,
                categoryId,
                audienceId,
                provinceId,
                cityId,
                minPrice,
                maxPrice,
                sort
        );
    }

    @GetMapping("/{serviceId}")
    @Operation(
            summary = "Get service details for booking",
            description = "Returns the service, its provider profile and "
                    + "portfolio/gallery images. Only active services of "
                    + "approved, active providers are visible."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Service found"),
            @ApiResponse(responseCode = "401",
                    description = "Authentication required"),
            @ApiResponse(responseCode = "403",
                    description = "Customer role required"),
            @ApiResponse(responseCode = "404",
                    description = "Service not found or not bookable")
    })
    public CustomerServiceDetailResponse getService(
            @Parameter(description = "Service id", required = true)
            @PathVariable Long serviceId
    ) {
        return catalogService.getServiceDetail(serviceId);
    }
}
