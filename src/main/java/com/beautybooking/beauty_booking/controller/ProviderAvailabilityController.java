package com.beautybooking.beauty_booking.controller;

import com.beautybooking.beauty_booking.dto.AvailabilityRequest;
import com.beautybooking.beauty_booking.dto.AvailabilityResponse;
import com.beautybooking.beauty_booking.service.AvailabilityService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/providers")
@Tag(name = "Booking",
        description = "Availability, quotes, payments and booking retrieval")
@PreAuthorize("hasRole('CUSTOMER')")
public class ProviderAvailabilityController {

    private final AvailabilityService availabilityService;

    public ProviderAvailabilityController(
            AvailabilityService availabilityService) {
        this.availabilityService = availabilityService;
    }

    @PostMapping("/{providerId}/availability")
    @Operation(
            summary = "Check provider availability for multiple services",
            description = "Calculates available start times from the "
                    + "provider's working hours, schedule exceptions and "
                    + "confirmed bookings. The combined duration of the "
                    + "selected services is used. This endpoint never "
                    + "reserves or blocks a slot."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200",
                    description = "Availability calculated"),
            @ApiResponse(responseCode = "400",
                    description = "Invalid date or service selection"),
            @ApiResponse(responseCode = "401",
                    description = "Authentication required"),
            @ApiResponse(responseCode = "403",
                    description = "Customer role required"),
            @ApiResponse(responseCode = "404",
                    description = "Provider not found or not eligible")
    })
    public AvailabilityResponse checkAvailability(
            @Parameter(description = "Provider id", required = true)
            @PathVariable Long providerId,
            @Valid @RequestBody AvailabilityRequest request
    ) {
        return availabilityService.checkAvailability(
                providerId,
                request.serviceIds(),
                request.date()
        );
    }
}
