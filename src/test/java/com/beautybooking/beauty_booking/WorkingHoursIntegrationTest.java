package com.beautybooking.beauty_booking;

import com.beautybooking.beauty_booking.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WorkingHoursIntegrationTest extends IntegrationTestSupport {

    private static final ZoneId TEHRAN = ZoneId.of("Asia/Tehran");

    private Map<String, Object> body(
            String dayOfWeek,
            String startTime,
            String endTime
    ) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("dayOfWeek", dayOfWeek);
        body.put("startTime", startTime);
        body.put("endTime", endTime);
        return body;
    }

    private String tokenFor(TestProvider provider) throws Exception {
        return login(provider.email(), provider.password());
    }

    @Test
    void providerCanReadOwnWeeklySchedule() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = tokenFor(provider);

        LocalDate date = tomorrow();
        long id = insertWorkingHours(
                provider.providerId(),
                date.getDayOfWeek().name(),
                "09:00",
                "12:00"
        );

        mockMvc.perform(
                        get("/api/v1/provider/working-hours")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value((int) id))
                .andExpect(jsonPath("$.items[0].dayOfWeek")
                        .value(date.getDayOfWeek().name()))
                .andExpect(jsonPath("$.items[0].startTime")
                        .value("09:00:00"))
                .andExpect(jsonPath("$.items[0].endTime")
                        .value("12:00:00"));
    }

    @Test
    void postCreatesIntervalWithGeneratedId() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = tokenFor(provider);
        String day = tomorrow().getDayOfWeek().name();

        MvcResult result = mockMvc.perform(
                        post("/api/v1/provider/working-hours")
                                .contentType(JSON)
                                .content(json(body(day, "09:00", "17:00")))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.dayOfWeek").value(day))
                .andExpect(jsonPath("$.startTime").value("09:00:00"))
                .andExpect(jsonPath("$.endTime").value("17:00:00"))
                .andReturn();

        long id = objectMapper
                .readTree(result.getResponse().getContentAsString())
                .get("id")
                .asLong();

        assertTrue(id > 0);

        assertEquals(1L, count(
                "SELECT count(*) FROM public.working_hours "
                        + "WHERE working_hours_id = ? AND provider_id = ?",
                id, provider.providerId()));

        assertEquals(day, jdbc.queryForObject(
                "SELECT day_of_week::text FROM public.working_hours "
                        + "WHERE working_hours_id = ?",
                String.class,
                id));
    }

    @Test
    void postCreatesIntervalOnlyForAuthenticatedProvider() throws Exception {

        TestProvider owner = createProvider("APPROVED");
        TestProvider other = createProvider("APPROVED");
        String ownerToken = tokenFor(owner);
        String otherToken = tokenFor(other);
        String day = tomorrow().getDayOfWeek().name();

        MvcResult result = mockMvc.perform(
                        post("/api/v1/provider/working-hours")
                                .contentType(JSON)
                                .content(json(body(day, "09:00", "17:00")))
                                .header("Authorization", bearer(ownerToken))
                )
                .andExpect(status().isCreated())
                .andReturn();

        long id = objectMapper
                .readTree(result.getResponse().getContentAsString())
                .get("id")
                .asLong();

        assertEquals(1L, count(
                "SELECT count(*) FROM public.working_hours "
                        + "WHERE working_hours_id = ? AND provider_id = ?",
                id, owner.providerId()));

        assertEquals(0L, count(
                "SELECT count(*) FROM public.working_hours "
                        + "WHERE provider_id = ?",
                other.providerId()));

        mockMvc.perform(
                        get("/api/v1/provider/working-hours")
                                .header("Authorization", bearer(otherToken))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void putMissingIntervalReturnsNotFoundAndDoesNotCreate() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = tokenFor(provider);
        String day = tomorrow().getDayOfWeek().name();

        mockMvc.perform(
                        put("/api/v1/provider/working-hours/{id}", 900001L)
                                .contentType(JSON)
                                .content(json(body(day, "09:00", "17:00")))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isNotFound());

        assertEquals(0L, count(
                "SELECT count(*) FROM public.working_hours "
                        + "WHERE provider_id = ?", provider.providerId()));
    }

    @Test
    void putUpdatesExistingInterval() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = tokenFor(provider);
        String day = tomorrow().getDayOfWeek().name();

        long id = insertWorkingHours(
                provider.providerId(), day, "09:00", "12:00");

        mockMvc.perform(
                        put("/api/v1/provider/working-hours/{id}", id)
                                .contentType(JSON)
                                .content(json(body(day, "10:00", "11:00")))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value((int) id));

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT start_time::text AS start_time, "
                        + "end_time::text AS end_time FROM public.working_hours "
                        + "WHERE working_hours_id = ?", id);

        assertEquals("10:00:00", row.get("start_time"));
        assertEquals("11:00:00", row.get("end_time"));
    }

    @Test
    void providerCannotModifyAnotherProvidersInterval() throws Exception {

        TestProvider owner = createProvider("APPROVED");
        LocalDate date = tomorrow();
        long id = insertWorkingHours(
                owner.providerId(),
                date.getDayOfWeek().name(),
                "09:00",
                "12:00"
        );

        TestProvider other = createProvider("APPROVED");
        String otherToken = tokenFor(other);

        mockMvc.perform(
                        put("/api/v1/provider/working-hours/{id}", id)
                                .contentType(JSON)
                                .content(json(body(
                                        date.getDayOfWeek().name(),
                                        "13:00",
                                        "14:00")))
                                .header("Authorization", bearer(otherToken))
                )
                .andExpect(status().isNotFound());

        mockMvc.perform(
                        delete("/api/v1/provider/working-hours/{id}", id)
                                .header("Authorization", bearer(otherToken))
                )
                .andExpect(status().isNotFound());

        assertEquals(1L, count(
                "SELECT count(*) FROM public.working_hours "
                        + "WHERE working_hours_id = ?", id));
    }

    @Test
    void invalidIntervalsAreRejected() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = tokenFor(provider);
        String day = tomorrow().getDayOfWeek().name();

        mockMvc.perform(
                        post("/api/v1/provider/working-hours")
                                .contentType(JSON)
                                .content(json(body(day, "12:00", "09:00")))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isBadRequest());

        mockMvc.perform(
                        post("/api/v1/provider/working-hours")
                                .contentType(JSON)
                                .content(json(body(day, "10:00", "10:00")))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isBadRequest());

        mockMvc.perform(
                        post("/api/v1/provider/working-hours")
                                .contentType(JSON)
                                .content(json(body("FUNDAY", "09:00", "10:00")))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isBadRequest());

        assertEquals(0L, count(
                "SELECT count(*) FROM public.working_hours "
                        + "WHERE provider_id = ?", provider.providerId()));
    }

    @Test
    void putInvalidIntervalIsRejected() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = tokenFor(provider);
        String day = tomorrow().getDayOfWeek().name();

        long id = insertWorkingHours(
                provider.providerId(), day, "09:00", "12:00");

        mockMvc.perform(
                        put("/api/v1/provider/working-hours/{id}", id)
                                .contentType(JSON)
                                .content(json(body(day, "12:00", "09:00")))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isBadRequest());

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT start_time::text AS start_time, "
                        + "end_time::text AS end_time FROM public.working_hours "
                        + "WHERE working_hours_id = ?", id);

        assertEquals("09:00:00", row.get("start_time"));
        assertEquals("12:00:00", row.get("end_time"));
    }

    @Test
    void overlappingIntervalsAreRejectedOnCreate() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = tokenFor(provider);
        String day = tomorrow().getDayOfWeek().name();

        insertWorkingHours(provider.providerId(), day, "09:00", "12:00");

        mockMvc.perform(
                        post("/api/v1/provider/working-hours")
                                .contentType(JSON)
                                .content(json(body(day, "11:00", "13:00")))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isConflict());

        assertEquals(1L, count(
                "SELECT count(*) FROM public.working_hours "
                        + "WHERE provider_id = ?", provider.providerId()));
    }

    @Test
    void overlappingIntervalsAreRejectedOnUpdate() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = tokenFor(provider);
        String day = tomorrow().getDayOfWeek().name();

        insertWorkingHours(provider.providerId(), day, "09:00", "12:00");
        long id = insertWorkingHours(
                provider.providerId(), day, "13:00", "15:00");

        mockMvc.perform(
                        put("/api/v1/provider/working-hours/{id}", id)
                                .contentType(JSON)
                                .content(json(body(day, "11:00", "14:00")))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isConflict());

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT start_time::text AS start_time, "
                        + "end_time::text AS end_time FROM public.working_hours "
                        + "WHERE working_hours_id = ?", id);

        assertEquals("13:00:00", row.get("start_time"));
        assertEquals("15:00:00", row.get("end_time"));
    }

    @Test
    void safeDeletionReturnsNoContent() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = tokenFor(provider);
        String day = tomorrow().getDayOfWeek().name();

        long id = insertWorkingHours(
                provider.providerId(), day, "07:00", "08:00");

        mockMvc.perform(
                        delete("/api/v1/provider/working-hours/{id}", id)
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isNoContent());

        assertEquals(0L, count(
                "SELECT count(*) FROM public.working_hours "
                        + "WHERE working_hours_id = ?", id));
    }

    @Test
    void deletionCannotInvalidateConfirmedBooking() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = tokenFor(provider);

        LocalDate date = tomorrow();
        String day = date.getDayOfWeek().name();

        long id = insertWorkingHours(
                provider.providerId(), day, "09:00", "12:00");

        OffsetDateTime startAt = date.atTime(10, 0)
                .atZone(TEHRAN).toOffsetDateTime();

        insertAppointment(
                createCustomer(),
                provider.providerId(),
                startAt,
                startAt.plusMinutes(60),
                "BOOKED",
                100000,
                60
        );

        mockMvc.perform(
                        delete("/api/v1/provider/working-hours/{id}", id)
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isConflict());

        assertEquals(1L, count(
                "SELECT count(*) FROM public.working_hours "
                        + "WHERE working_hours_id = ?", id));
    }

    @Test
    void updateCannotInvalidateConfirmedBooking() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = tokenFor(provider);

        LocalDate date = tomorrow();
        String day = date.getDayOfWeek().name();

        long id = insertWorkingHours(
                provider.providerId(), day, "09:00", "12:00");

        OffsetDateTime startAt = date.atTime(10, 0)
                .atZone(TEHRAN).toOffsetDateTime();

        insertAppointment(
                createCustomer(),
                provider.providerId(),
                startAt,
                startAt.plusMinutes(60),
                "BOOKED",
                100000,
                60
        );

        mockMvc.perform(
                        put("/api/v1/provider/working-hours/{id}", id)
                                .contentType(JSON)
                                .content(json(body(day, "13:00", "17:00")))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isConflict());

        // A change that still covers the booking is allowed.
        mockMvc.perform(
                        put("/api/v1/provider/working-hours/{id}", id)
                                .contentType(JSON)
                                .content(json(body(day, "09:00", "13:00")))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk());
    }

    @Test
    void movingIntervalAwayFromBookedDayIsRejected() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = tokenFor(provider);

        LocalDate date = tomorrow();
        String day = date.getDayOfWeek().name();
        String otherDay = date.plusDays(1).getDayOfWeek().name();

        long id = insertWorkingHours(
                provider.providerId(), day, "09:00", "12:00");

        OffsetDateTime startAt = date.atTime(10, 0)
                .atZone(TEHRAN).toOffsetDateTime();

        insertAppointment(
                createCustomer(),
                provider.providerId(),
                startAt,
                startAt.plusMinutes(60),
                "BOOKED",
                100000,
                60
        );

        mockMvc.perform(
                        put("/api/v1/provider/working-hours/{id}", id)
                                .contentType(JSON)
                                .content(json(body(otherDay, "09:00", "12:00")))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isConflict());
    }

    @Test
    void workingHoursEndpointsRequireProviderRole() throws Exception {

        mockMvc.perform(get("/api/v1/provider/working-hours"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(
                        post("/api/v1/provider/working-hours")
                                .contentType(JSON)
                                .content(json(body(
                                        "MONDAY", "09:00", "10:00")))
                )
                .andExpect(status().isUnauthorized());

        TestAccount customer = createCustomerAccount();
        String customerToken = login(
                customer.email(), customer.password());

        mockMvc.perform(
                        get("/api/v1/provider/working-hours")
                                .header("Authorization", bearer(customerToken))
                )
                .andExpect(status().isForbidden());

        mockMvc.perform(
                        delete("/api/v1/provider/working-hours/1")
                                .header("Authorization", bearer(customerToken))
                )
                .andExpect(status().isForbidden());

        mockMvc.perform(
                        put("/api/v1/provider/working-hours/1")
                                .contentType(JSON)
                                .content(json(body(
                                        "MONDAY", "09:00", "10:00")))
                                .header("Authorization", bearer(customerToken))
                )
                .andExpect(status().isForbidden());

        mockMvc.perform(
                        post("/api/v1/provider/working-hours")
                                .contentType(JSON)
                                .content(json(body(
                                        "MONDAY", "09:00", "10:00")))
                                .header("Authorization", bearer(customerToken))
                )
                .andExpect(status().isForbidden());

        TestAccount admin = createAdminAccount();
        String adminToken = login(admin.email(), admin.password());

        mockMvc.perform(
                        post("/api/v1/provider/working-hours")
                                .contentType(JSON)
                                .content(json(body(
                                        "MONDAY", "09:00", "10:00")))
                                .header("Authorization", bearer(adminToken))
                )
                .andExpect(status().isForbidden());
    }

    @Test
    void providerIsNotApprovedButOwnsProfileCanStillManageSchedule()
            throws Exception {

        TestProvider provider = createProvider("PENDING");
        String token = tokenFor(provider);
        String day = tomorrow().getDayOfWeek().name();

        long id = insertWorkingHours(
                provider.providerId(), day, "09:00", "10:00");

        mockMvc.perform(
                        get("/api/v1/provider/working-hours")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value((int) id));

        assertTrue(count(
                "SELECT count(*) FROM public.working_hours "
                        + "WHERE provider_id = ?", provider.providerId()) == 1);
    }
}
