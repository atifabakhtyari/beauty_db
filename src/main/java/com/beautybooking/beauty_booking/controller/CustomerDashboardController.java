package com.beautybooking.beauty_booking.controller;

import com.beautybooking.beauty_booking.dto.CustomerDashboardResponse;
import com.beautybooking.beauty_booking.service.CustomerDashboardService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/customer/dashboard")
@Tag(name = "Customer Dashboard",
        description = "Initial data required to load the customer dashboard")
@PreAuthorize("hasRole('CUSTOMER')")
public class CustomerDashboardController {

    private final CustomerDashboardService dashboardService;

    public CustomerDashboardController(
            CustomerDashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping
    @Operation(
            summary = "Load the customer dashboard",
            description = "Returns service categories, featured providers, "
                    + "the authenticated customer's upcoming bookings and a "
                    + "booking summary. Only the caller's own bookings are "
                    + "included."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200",
                    description = "Dashboard loaded"),
            @ApiResponse(responseCode = "401",
                    description = "Authentication required"),
            @ApiResponse(responseCode = "403",
                    description = "Customer role required")
    })
    public CustomerDashboardResponse getDashboard() {
        return dashboardService.getDashboard();
    }
}
