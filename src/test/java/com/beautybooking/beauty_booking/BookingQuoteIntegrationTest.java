package com.beautybooking.beauty_booking;

import com.beautybooking.beauty_booking.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BookingQuoteIntegrationTest extends IntegrationTestSupport {

    private static final ZoneId TEHRAN = ZoneId.of("Asia/Tehran");

    private Map<String, Object> quoteBody(
            long providerId,
            List<Long> serviceIds,
            OffsetDateTime startAt
    ) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("providerId", providerId);
        body.put("serviceIds", serviceIds);
        body.put("startAt", startAt.toString());
        body.put("customerNote", "Test note");
        return body;
    }

    @Test
    void validQuoteIsCreatedWithDatabasePriceAndDuration()
            throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        long first = insertService(
                provider.providerId(), "Quote A", 100000, 30, true);
        long second = insertService(
                provider.providerId(), "Quote B", 200000, 60, true);

        LocalDate date = tomorrow();
        insertWorkingHours(
                provider.providerId(),
                date.getDayOfWeek().name(),
                "09:00",
                "18:00"
        );

        OffsetDateTime startAt = date.atTime(10, 0)
                .atZone(TEHRAN).toOffsetDateTime();

        Map<String, Object> body = quoteBody(
                provider.providerId(), List.of(first, second), startAt);
        // A client-supplied amount must be ignored by the server.
        body.put("totalPrice", 1);
        body.put("totalAmount", 1);

        String response = mockMvc.perform(
                        post("/api/v1/bookings/quotes")
                                .contentType(JSON)
                                .content(json(body))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.providerId")
                        .value((int) provider.providerId()))
                .andExpect(jsonPath("$.totalDurationMinutes").value(90))
                .andExpect(jsonPath("$.totalAmount").value(300000))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andReturn()
                .getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

        var json = objectMapper.readTree(response);
        long bookingId = json.path("bookingId").asLong();

        OffsetDateTime expiresAt = OffsetDateTime.parse(
                json.path("expiresAt").asText());

        assertNotNull(expiresAt);
        assertTrue(expiresAt.isAfter(OffsetDateTime.now(TEHRAN)),
                "Quote expiry must be in the future");
        assertTrue(expiresAt.isBefore(
                        OffsetDateTime.now(TEHRAN).plus(16, ChronoUnit.MINUTES)),
                "Quote expiry must respect the configured window");

        Map<String, Object> appointment = jdbc.queryForMap(
                """
                SELECT status::text AS status, total_price,
                       total_duration_minutes, expires_at
                FROM public.appointments WHERE appointment_id = ?
                """,
                bookingId);

        assertEquals("PENDING_PAYMENT", appointment.get("status"));
        assertEquals(300000L,
                ((Number) appointment.get("total_price")).longValue());
        assertEquals(90,
                ((Number) appointment.get("total_duration_minutes")).intValue());
        assertNotNull(appointment.get("expires_at"));

        assertEquals(2L, count(
                "SELECT count(*) FROM public.appointment_items "
                        + "WHERE appointment_id = ?", bookingId));
    }

    @Test
    void invalidAndForeignServicesAreRejected() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        insertService(provider.providerId(), "Own service", 100000, 30, true);

        TestProvider other = createProvider("APPROVED");
        long foreign = insertService(
                other.providerId(), "Foreign service", 100000, 30, true);

        LocalDate date = tomorrow();
        insertWorkingHours(
                provider.providerId(),
                date.getDayOfWeek().name(),
                "09:00",
                "18:00"
        );
        OffsetDateTime startAt = date.atTime(10, 0)
                .atZone(TEHRAN).toOffsetDateTime();

        mockMvc.perform(
                        post("/api/v1/bookings/quotes")
                                .contentType(JSON)
                                .content(json(quoteBody(
                                        provider.providerId(),
                                        List.of(99999999L),
                                        startAt)))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isBadRequest());

        mockMvc.perform(
                        post("/api/v1/bookings/quotes")
                                .contentType(JSON)
                                .content(json(quoteBody(
                                        provider.providerId(),
                                        List.of(foreign),
                                        startAt)))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isBadRequest());
    }

    @Test
    void unavailableSlotCannotBeQuoted() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        long service = insertService(
                provider.providerId(), "Unavailable service",
                100000, 30, true);

        LocalDate date = tomorrow();
        insertWorkingHours(
                provider.providerId(),
                date.getDayOfWeek().name(),
                "09:00",
                "12:00"
        );

        // 08:00 is outside the working hours.
        OffsetDateTime outsideHours = date.atTime(8, 0)
                .atZone(TEHRAN).toOffsetDateTime();

        mockMvc.perform(
                        post("/api/v1/bookings/quotes")
                                .contentType(JSON)
                                .content(json(quoteBody(
                                        provider.providerId(),
                                        List.of(service),
                                        outsideHours)))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isConflict());
    }

    @Test
    void ineligibleProviderReturnsNotFound() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider pending = createProvider("PENDING");
        long service = insertService(
                pending.providerId(), "Pending service", 100000, 30, true);

        mockMvc.perform(
                        post("/api/v1/bookings/quotes")
                                .contentType(JSON)
                                .content(json(quoteBody(
                                        pending.providerId(),
                                        List.of(service),
                                        tomorrow().atTime(10, 0)
                                                .atZone(TEHRAN)
                                                .toOffsetDateTime())))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isNotFound());
    }

    @Test
    void quoteRequiresCustomerRole() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        long service = insertService(
                provider.providerId(), "Role service", 100000, 30, true);
        OffsetDateTime startAt = tomorrow().atTime(10, 0)
                .atZone(TEHRAN).toOffsetDateTime();

        mockMvc.perform(
                        post("/api/v1/bookings/quotes")
                                .contentType(JSON)
                                .content(json(quoteBody(
                                        provider.providerId(),
                                        List.of(service), startAt)))
                )
                .andExpect(status().isUnauthorized());

        String token = login(provider.email(), provider.password());

        mockMvc.perform(
                        post("/api/v1/bookings/quotes")
                                .contentType(JSON)
                                .content(json(quoteBody(
                                        provider.providerId(),
                                        List.of(service), startAt)))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isForbidden());
    }
}
