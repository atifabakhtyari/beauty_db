package com.beautybooking.beauty_booking;

import com.beautybooking.beauty_booking.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BookingRetrievalIntegrationTest extends IntegrationTestSupport {

    private static final ZoneId TEHRAN = ZoneId.of("Asia/Tehran");

    private long createQuote(
            String token,
            long providerId,
            long serviceId
    ) throws Exception {

        LocalDate date = tomorrow();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("providerId", providerId);
        body.put("serviceIds", List.of(serviceId));
        body.put("startAt", date.atTime(10, 0)
                .atZone(TEHRAN).toOffsetDateTime().toString());

        String response = mockMvc.perform(
                        post("/api/v1/bookings/quotes")
                                .contentType(JSON)
                                .content(json(body))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

        return objectMapper.readTree(response).path("bookingId").asLong();
    }

    @Test
    void ownerCanRetrieveConfirmedBookingWithReceipt() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        long service = insertService(
                provider.providerId(), "Retrieve service", 200000, 45, true);

        LocalDate date = tomorrow();
        insertWorkingHours(
                provider.providerId(),
                date.getDayOfWeek().name(),
                "09:00",
                "18:00"
        );

        long bookingId = createQuote(
                token, provider.providerId(), service);

        mockMvc.perform(
                        post("/api/v1/bookings/{id}/payment-attempts", bookingId)
                                .contentType(JSON)
                                .content("{}")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isCreated());

        mockMvc.perform(
                        get("/api/v1/bookings/{id}", bookingId)
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bookingId").value((int) bookingId))
                .andExpect(jsonPath("$.status").value("BOOKED"))
                .andExpect(jsonPath("$.providerName").value("Test Salon"))
                .andExpect(jsonPath("$.totalAmount").value(200000))
                .andExpect(jsonPath("$.totalDurationMinutes").value(45))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.payment.status").value("SUCCEEDED"))
                .andExpect(jsonPath("$.payment.reference").isNotEmpty())
                .andExpect(jsonPath("$.payment.currency").value("IRR"));
    }

    @Test
    void unpaidQuoteIsReturnedWithPendingPaymentStatus() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        long service = insertService(
                provider.providerId(), "Quote only", 200000, 30, true);

        LocalDate date = tomorrow();
        insertWorkingHours(
                provider.providerId(),
                date.getDayOfWeek().name(),
                "09:00",
                "18:00"
        );

        long bookingId = createQuote(
                token, provider.providerId(), service);

        mockMvc.perform(
                        get("/api/v1/bookings/{id}", bookingId)
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.payment")
                        .value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.expiresAt").isNotEmpty());
    }

    @Test
    void anotherCustomerCannotRetrieveTheBooking() throws Exception {

        TestAccount owner = createCustomerAccount();
        String ownerToken = login(owner.email(), owner.password());

        TestProvider provider = createProvider("APPROVED");
        long service = insertService(
                provider.providerId(), "Private service", 200000, 30, true);

        LocalDate date = tomorrow();
        insertWorkingHours(
                provider.providerId(),
                date.getDayOfWeek().name(),
                "09:00",
                "18:00"
        );

        long bookingId = createQuote(
                ownerToken, provider.providerId(), service);

        TestAccount intruder = createCustomerAccount();
        String intruderToken = login(
                intruder.email(), intruder.password());

        mockMvc.perform(
                        get("/api/v1/bookings/{id}", bookingId)
                                .header("Authorization", bearer(intruderToken))
                )
                .andExpect(status().isNotFound());
    }

    @Test
    void missingBookingReturnsNotFound() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        mockMvc.perform(
                        get("/api/v1/bookings/{id}", 99999999)
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isNotFound());
    }

    @Test
    void expiredQuoteIsReportedAsCancelled() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        OffsetDateTime startAt = tomorrow().atTime(10, 0)
                .atZone(TEHRAN).toOffsetDateTime();

        long bookingId = insertAppointment(
                customer.userId(),
                provider.providerId(),
                startAt,
                startAt.plusMinutes(30),
                "PENDING_PAYMENT",
                100000,
                30
        );

        jdbc.update(
                "UPDATE public.appointments SET expires_at = now() - "
                        + "interval '1 minute' WHERE appointment_id = ?",
                bookingId);

        mockMvc.perform(
                        get("/api/v1/bookings/{id}", bookingId)
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertEquals("QUOTE_EXPIRED", jdbc.queryForObject(
                "SELECT cancellation_reason FROM public.appointments "
                        + "WHERE appointment_id = ?",
                String.class, bookingId));
    }

    @Test
    void bookingRetrievalRequiresCustomerRole() throws Exception {

        mockMvc.perform(get("/api/v1/bookings/1"))
                .andExpect(status().isUnauthorized());

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        mockMvc.perform(
                        get("/api/v1/bookings/1")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isForbidden());
    }
}
