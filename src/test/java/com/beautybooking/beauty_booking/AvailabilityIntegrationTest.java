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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AvailabilityIntegrationTest extends IntegrationTestSupport {

    private static final ZoneId TEHRAN = ZoneId.of("Asia/Tehran");

    private Map<String, Object> availabilityBody(
            List<Long> serviceIds,
            LocalDate date
    ) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("serviceIds", serviceIds);
        body.put("date", date.toString());
        return body;
    }

    @Test
    void availabilityCombinesDurationsAndPriceFromDatabase()
            throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        long first = insertService(
                provider.providerId(), "Availability A", 100000, 30, true);
        long second = insertService(
                provider.providerId(), "Availability B", 200000, 60, true);

        LocalDate date = tomorrow();
        insertWorkingHours(
                provider.providerId(),
                date.getDayOfWeek().name(),
                "09:00",
                "12:00"
        );

        mockMvc.perform(
                        post("/api/v1/providers/{id}/availability",
                                provider.providerId())
                                .contentType(JSON)
                                .content(json(availabilityBody(
                                        List.of(first, second), date)))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.providerId")
                        .value((int) provider.providerId()))
                .andExpect(jsonPath("$.date").value(date.toString()))
                .andExpect(jsonPath("$.totalDurationMinutes").value(90))
                .andExpect(jsonPath("$.totalPrice").value(300000))
                .andExpect(jsonPath("$.slots.length()").value(4))
                .andExpect(jsonPath("$.slots[0].startAt").exists());
    }

    @Test
    void confirmedBookingBlocksOverlappingSlots() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        long service = insertService(
                provider.providerId(), "Blocked service", 100000, 30, true);

        LocalDate date = tomorrow();
        insertWorkingHours(
                provider.providerId(),
                date.getDayOfWeek().name(),
                "09:00",
                "12:00"
        );

        OffsetDateTime bookedStart = date.atTime(10, 0)
                .atZone(TEHRAN).toOffsetDateTime();
        insertAppointment(
                createCustomer(),
                provider.providerId(),
                bookedStart,
                bookedStart.plusMinutes(60),
                "BOOKED",
                100000,
                60
        );

        String response = mockMvc.perform(
                        post("/api/v1/providers/{id}/availability",
                                provider.providerId())
                                .contentType(JSON)
                                .content(json(availabilityBody(
                                        List.of(service), date)))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

        var slots = objectMapper.readTree(response).path("slots");

        boolean blockedSlotPresent = false;

        for (var slot : slots) {
            OffsetDateTime start = OffsetDateTime.parse(
                    slot.path("startAt").asText());
            if (start.atZoneSameInstant(TEHRAN).toLocalTime()
                    .equals(java.time.LocalTime.of(10, 0))) {
                blockedSlotPresent = true;
            }
        }

        assertFalse(blockedSlotPresent,
                "A slot overlapping a confirmed booking must not be offered");
        assertEquals(4, slots.size());
    }

    @Test
    void servicesFromAnotherProviderAreRejected() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        TestProvider other = createProvider("APPROVED");
        long otherService = insertService(
                other.providerId(), "Foreign service", 100000, 30, true);

        mockMvc.perform(
                        post("/api/v1/providers/{id}/availability",
                                provider.providerId())
                                .contentType(JSON)
                                .content(json(availabilityBody(
                                        List.of(otherService), tomorrow())))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isBadRequest());
    }

    @Test
    void invalidDatesAndEmptySelectionsAreRejected() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        long service = insertService(
                provider.providerId(), "Date service", 100000, 30, true);

        LocalDate past = LocalDate.now(TEHRAN).minusDays(1);

        mockMvc.perform(
                        post("/api/v1/providers/{id}/availability",
                                provider.providerId())
                                .contentType(JSON)
                                .content(json(availabilityBody(
                                        List.of(service), past)))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isBadRequest());

        mockMvc.perform(
                        post("/api/v1/providers/{id}/availability",
                                provider.providerId())
                                .contentType(JSON)
                                .content(json(availabilityBody(
                                        List.of(), tomorrow())))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isBadRequest());
    }

    @Test
    void availabilityCheckDoesNotCreateBookings() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        long service = insertService(
                provider.providerId(), "No side effect", 100000, 30, true);

        LocalDate date = tomorrow();
        insertWorkingHours(
                provider.providerId(),
                date.getDayOfWeek().name(),
                "09:00",
                "12:00"
        );

        long before = count(
                "SELECT count(*) FROM public.appointments WHERE provider_id = ?",
                provider.providerId());

        mockMvc.perform(
                        post("/api/v1/providers/{id}/availability",
                                provider.providerId())
                                .contentType(JSON)
                                .content(json(availabilityBody(
                                        List.of(service), date)))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk());

        long after = count(
                "SELECT count(*) FROM public.appointments WHERE provider_id = ?",
                provider.providerId());

        assertEquals(before, after,
                "Availability checks must not create or reserve bookings");
    }

    @Test
    void availabilityRequiresCustomerRole() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        long service = insertService(
                provider.providerId(), "Role service", 100000, 30, true);

        mockMvc.perform(
                        post("/api/v1/providers/{id}/availability",
                                provider.providerId())
                                .contentType(JSON)
                                .content(json(availabilityBody(
                                        List.of(service), tomorrow())))
                )
                .andExpect(status().isUnauthorized());

        String providerToken = login(provider.email(), provider.password());

        mockMvc.perform(
                        post("/api/v1/providers/{id}/availability",
                                provider.providerId())
                                .contentType(JSON)
                                .content(json(availabilityBody(
                                        List.of(service), tomorrow())))
                                .header("Authorization", bearer(providerToken))
                )
                .andExpect(status().isForbidden());
    }
}
