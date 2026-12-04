package com.beautybooking.beauty_booking;

import com.beautybooking.beauty_booking.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CustomerDashboardIntegrationTest extends IntegrationTestSupport {

    private static final ZoneId TEHRAN = ZoneId.of("Asia/Tehran");

    @Test
    void customerCanLoadDashboardFromDatabase() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        mockMvc.perform(
                        get("/api/v1/customer/dashboard")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categories").isArray())
                .andExpect(jsonPath("$.categories[*].id",
                        hasItem("hair")))
                .andExpect(jsonPath("$.featuredProviders").isArray())
                .andExpect(jsonPath("$.upcomingBookings").isArray())
                .andExpect(jsonPath("$.summary.totalBookings").value(0))
                .andExpect(jsonPath("$.summary.upcomingBookings").value(0));
    }

    @Test
    void dashboardIncludesOnlyTheCallersUpcomingBooking() throws Exception {

        TestAccount customer = createCustomerAccount();
        TestProvider provider = createProvider("APPROVED");

        LocalDate date = LocalDate.now(TEHRAN).plusDays(1);
        OffsetDateTime start = date.atTime(10, 0)
                .atZone(TEHRAN).toOffsetDateTime();
        long appointmentId = insertAppointment(
                customer.userId(),
                provider.providerId(),
                start,
                start.plusMinutes(60),
                "BOOKED",
                150000,
                60
        );

        // Another customer's booking must never appear on this dashboard.
        TestAccount other = createCustomerAccount();
        insertAppointment(
                other.userId(),
                provider.providerId(),
                start.plusHours(1),
                start.plusHours(2),
                "BOOKED",
                100000,
                60
        );

        String token = login(customer.email(), customer.password());

        mockMvc.perform(
                        get("/api/v1/customer/dashboard")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.upcomingBookings.length()").value(1))
                .andExpect(jsonPath("$.upcomingBookings[0].appointmentId")
                        .value((int) appointmentId))
                .andExpect(jsonPath("$.summary.totalBookings").value(1))
                .andExpect(jsonPath("$.summary.upcomingBookings").value(1));
    }

    @Test
    void unauthenticatedRequestIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/customer/dashboard"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void providerCannotAccessCustomerDashboard() throws Exception {
        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        mockMvc.perform(
                        get("/api/v1/customer/dashboard")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isForbidden());
    }

    @Test
    void featuredProvidersComeFromApprovedProvidersWithActiveServices()
            throws Exception {

        TestAccount customer = createCustomerAccount();
        TestProvider approved = createProvider("APPROVED");
        insertService(approved.providerId(), "Featured cut", 100000, 30, true);

        TestProvider pending = createProvider("PENDING");
        insertService(pending.providerId(), "Pending cut", 100000, 30, true);

        String token = login(customer.email(), customer.password());

        mockMvc.perform(
                        get("/api/v1/customer/dashboard")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.featuredProviders[*].providerId",
                        hasItem((int) approved.providerId())))
                .andExpect(jsonPath("$.featuredProviders[*].providerId",
                        org.hamcrest.Matchers.not(
                                hasItem((int) pending.providerId()))))
                .andExpect(jsonPath("$.featuredProviders.length()",
                        greaterThanOrEqualTo(1)));
    }
}
