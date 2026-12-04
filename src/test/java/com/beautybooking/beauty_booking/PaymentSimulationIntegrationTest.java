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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PaymentSimulationIntegrationTest extends IntegrationTestSupport {

    private static final ZoneId TEHRAN = ZoneId.of("Asia/Tehran");

    private long createQuote(
            String token,
            long providerId,
            long serviceId,
            OffsetDateTime startAt
    ) throws Exception {

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("providerId", providerId);
        body.put("serviceIds", List.of(serviceId));
        body.put("startAt", startAt.toString());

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

    private void prepareSchedule(TestProvider provider) {
        LocalDate date = tomorrow();
        insertWorkingHours(
                provider.providerId(),
                date.getDayOfWeek().name(),
                "09:00",
                "18:00"
        );
    }

    private OffsetDateTime startAtTomorrow() {
        return tomorrow().atTime(10, 0)
                .atZone(TEHRAN).toOffsetDateTime();
    }

    @Test
    void successfulPaymentConfirmsBooking() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        long service = insertService(
                provider.providerId(), "Pay service", 150000, 30, true);
        prepareSchedule(provider);

        long bookingId = createQuote(
                token, provider.providerId(), service, startAtTomorrow());

        mockMvc.perform(
                        post("/api/v1/bookings/{id}/payment-attempts", bookingId)
                                .contentType(JSON)
                                .content("{\"simulateFailure\":false}")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bookingId").value((int) bookingId))
                .andExpect(jsonPath("$.paymentStatus").value("SUCCEEDED"))
                .andExpect(jsonPath("$.bookingStatus").value("BOOKED"))
                .andExpect(jsonPath("$.bookingConfirmed").value(true))
                .andExpect(jsonPath("$.amount").value(150000))
                .andExpect(jsonPath("$.currency").value("IRR"))
                .andExpect(jsonPath("$.gatewayName").value("SIMULATED"))
                .andExpect(jsonPath("$.reference").isNotEmpty());

        assertEquals("BOOKED", jdbc.queryForObject(
                "SELECT status::text FROM public.appointments "
                        + "WHERE appointment_id = ?",
                String.class, bookingId));
        assertEquals(1L, count(
                "SELECT count(*) FROM public.payments "
                        + "WHERE appointment_id = ? AND status = 'SUCCEEDED'",
                bookingId));
    }

    @Test
    void failedPaymentDoesNotConfirmBooking() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        long service = insertService(
                provider.providerId(), "Fail service", 150000, 30, true);
        prepareSchedule(provider);

        long bookingId = createQuote(
                token, provider.providerId(), service, startAtTomorrow());

        mockMvc.perform(
                        post("/api/v1/bookings/{id}/payment-attempts", bookingId)
                                .contentType(JSON)
                                .content("{\"simulateFailure\":true}")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paymentStatus").value("FAILED"))
                .andExpect(jsonPath("$.bookingStatus")
                        .value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.bookingConfirmed").value(false));

        assertEquals("PENDING_PAYMENT", jdbc.queryForObject(
                "SELECT status::text FROM public.appointments "
                        + "WHERE appointment_id = ?",
                String.class, bookingId));
        assertEquals(1L, count(
                "SELECT count(*) FROM public.payments "
                        + "WHERE appointment_id = ? AND status = 'FAILED'",
                bookingId));
    }

    @Test
    void anotherCustomerCannotPayTheBooking() throws Exception {

        TestAccount owner = createCustomerAccount();
        String ownerToken = login(owner.email(), owner.password());

        TestProvider provider = createProvider("APPROVED");
        long service = insertService(
                provider.providerId(), "Owner service", 150000, 30, true);
        prepareSchedule(provider);

        long bookingId = createQuote(
                ownerToken, provider.providerId(), service, startAtTomorrow());

        TestAccount intruder = createCustomerAccount();
        String intruderToken = login(
                intruder.email(), intruder.password());

        mockMvc.perform(
                        post("/api/v1/bookings/{id}/payment-attempts", bookingId)
                                .contentType(JSON)
                                .content("{}")
                                .header("Authorization", bearer(intruderToken))
                )
                .andExpect(status().isNotFound());

        assertEquals(0L, count(
                "SELECT count(*) FROM public.payments WHERE appointment_id = ?",
                bookingId));
    }

    @Test
    void duplicateSuccessfulPaymentIsPrevented() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        long service = insertService(
                provider.providerId(), "Duplicate service", 150000, 30, true);
        prepareSchedule(provider);

        long bookingId = createQuote(
                token, provider.providerId(), service, startAtTomorrow());

        mockMvc.perform(
                        post("/api/v1/bookings/{id}/payment-attempts", bookingId)
                                .contentType(JSON)
                                .content("{}")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isCreated());

        mockMvc.perform(
                        post("/api/v1/bookings/{id}/payment-attempts", bookingId)
                                .contentType(JSON)
                                .content("{}")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isConflict());

        assertEquals(1L, count(
                "SELECT count(*) FROM public.payments "
                        + "WHERE appointment_id = ? AND status = 'SUCCEEDED'",
                bookingId));
    }

    @Test
    void failedAttemptCanBeRetriedSuccessfully() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        long service = insertService(
                provider.providerId(), "Retry service", 150000, 30, true);
        prepareSchedule(provider);

        long bookingId = createQuote(
                token, provider.providerId(), service, startAtTomorrow());

        mockMvc.perform(
                        post("/api/v1/bookings/{id}/payment-attempts", bookingId)
                                .contentType(JSON)
                                .content("{\"simulateFailure\":true}")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paymentStatus").value("FAILED"));

        mockMvc.perform(
                        post("/api/v1/bookings/{id}/payment-attempts", bookingId)
                                .contentType(JSON)
                                .content("{}")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paymentStatus").value("SUCCEEDED"))
                .andExpect(jsonPath("$.bookingStatus").value("BOOKED"));

        assertEquals(2L, count(
                "SELECT count(*) FROM public.payments WHERE appointment_id = ?",
                bookingId));
    }

    @Test
    void expiredQuoteIsRejectedAndCancelled() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");

        OffsetDateTime startAt = startAtTomorrow();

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
                        post("/api/v1/bookings/{id}/payment-attempts", bookingId)
                                .contentType(JSON)
                                .content("{}")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isConflict());

        assertEquals("CANCELLED", jdbc.queryForObject(
                "SELECT status::text FROM public.appointments "
                        + "WHERE appointment_id = ?",
                String.class, bookingId));
        assertEquals("QUOTE_EXPIRED", jdbc.queryForObject(
                "SELECT cancellation_reason FROM public.appointments "
                        + "WHERE appointment_id = ?",
                String.class, bookingId));
    }

    @Test
    void amountIsAlwaysTakenFromTheStoredBooking() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        long service = insertService(
                provider.providerId(), "Amount service", 175000, 30, true);
        prepareSchedule(provider);

        long bookingId = createQuote(
                token, provider.providerId(), service, startAtTomorrow());

        mockMvc.perform(
                        post("/api/v1/bookings/{id}/payment-attempts", bookingId)
                                .contentType(JSON)
                                .content("{\"simulateFailure\":false,"
                                        + "\"amount\":1,\"totalPrice\":1}")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value(175000));

        assertEquals(175000L, ((Number) jdbc.queryForObject(
                "SELECT amount FROM public.payments WHERE appointment_id = ?",
                Long.class, bookingId)).longValue());
    }

    @Test
    void paymentFailsWhenSlotWasBookedMeanwhile() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        long service = insertService(
                provider.providerId(), "Race service", 150000, 30, true);
        prepareSchedule(provider);

        OffsetDateTime startAt = startAtTomorrow();

        long bookingId = createQuote(
                token, provider.providerId(), service, startAt);

        // Another confirmed booking takes the slot after the quote.
        insertAppointment(
                createCustomer(),
                provider.providerId(),
                startAt,
                startAt.plusMinutes(30),
                "BOOKED",
                150000,
                30
        );

        mockMvc.perform(
                        post("/api/v1/bookings/{id}/payment-attempts", bookingId)
                                .contentType(JSON)
                                .content("{}")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isConflict());

        assertEquals("PENDING_PAYMENT", jdbc.queryForObject(
                "SELECT status::text FROM public.appointments "
                        + "WHERE appointment_id = ?",
                String.class, bookingId));
        assertEquals(0L, count(
                "SELECT count(*) FROM public.payments "
                        + "WHERE appointment_id = ? AND status = 'SUCCEEDED'",
                bookingId));
    }
}
