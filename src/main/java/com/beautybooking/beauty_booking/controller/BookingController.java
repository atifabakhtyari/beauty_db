package com.beautybooking.beauty_booking.controller;

import com.beautybooking.beauty_booking.dto.BookingDetailsResponse;
import com.beautybooking.beauty_booking.dto.BookingQuoteResponse;
import com.beautybooking.beauty_booking.dto.CreateBookingQuoteRequest;
import com.beautybooking.beauty_booking.dto.PaymentAttemptRequest;
import com.beautybooking.beauty_booking.dto.PaymentAttemptResponse;
import com.beautybooking.beauty_booking.service.BookingService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/bookings")
@PreAuthorize("hasRole('CUSTOMER')")
public class BookingController {

    private final BookingService bookingService;

    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @PostMapping("/quotes")
    @Tag(name = "Booking")
    @Operation(
            summary = "Create a booking quote",
            description = "Validates that all services belong to the "
                    + "provider, re-checks availability on the server and "
                    + "calculates price/duration from database values. A "
                    + "quote is not a confirmed booking and does not reserve "
                    + "the slot."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Quote created"),
            @ApiResponse(responseCode = "400",
                    description = "Invalid request or service selection"),
            @ApiResponse(responseCode = "401",
                    description = "Authentication required"),
            @ApiResponse(responseCode = "403",
                    description = "Customer role required"),
            @ApiResponse(responseCode = "404",
                    description = "Provider not found or not eligible"),
            @ApiResponse(responseCode = "409",
                    description = "Requested slot is not available")
    })
    public ResponseEntity<BookingQuoteResponse> createQuote(
            @Valid @RequestBody CreateBookingQuoteRequest request
    ) {
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(bookingService.createQuote(request));
    }

    @PostMapping("/{bookingId}/payment-attempts")
    @Tag(name = "Payment Simulation")
    @Operation(
            summary = "Simulate a payment attempt",
            description = "Records a simulated payment for the caller's own "
                    + "quote. The amount is always taken from the stored "
                    + "booking. A successful attempt confirms the booking "
                    + "(BOOKED); a failed attempt leaves it unpaid. No real "
                    + "gateway is contacted."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201",
                    description = "Payment attempt recorded"),
            @ApiResponse(responseCode = "401",
                    description = "Authentication required"),
            @ApiResponse(responseCode = "403",
                    description = "Customer role required"),
            @ApiResponse(responseCode = "404",
                    description = "Booking not found for this customer"),
            @ApiResponse(responseCode = "409",
                    description = "Already paid, expired, invalid status or "
                            + "slot no longer available")
    })
    public ResponseEntity<PaymentAttemptResponse> simulatePayment(
            @Parameter(description = "Booking id", required = true)
            @PathVariable Long bookingId,
            @RequestBody(required = false) PaymentAttemptRequest request
    ) {
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(bookingService.pay(bookingId, request));
    }

    @GetMapping("/{bookingId}")
    @Tag(name = "Booking")
    @Operation(
            summary = "Get booking status and receipt",
            description = "Returns the caller's own booking, its items, "
                    + "status and the latest payment receipt."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Booking returned"),
            @ApiResponse(responseCode = "401",
                    description = "Authentication required"),
            @ApiResponse(responseCode = "403",
                    description = "Customer role required"),
            @ApiResponse(responseCode = "404",
                    description = "Booking not found for this customer")
    })
    public BookingDetailsResponse getBooking(
            @Parameter(description = "Booking id", required = true)
            @PathVariable Long bookingId
    ) {
        return bookingService.getBooking(bookingId);
    }
}
