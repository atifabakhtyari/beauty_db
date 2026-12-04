package com.beautybooking.beauty_booking;

import com.beautybooking.beauty_booking.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Cross-endpoint authorization matrix for the new API groups.
 * Ownership rules are additionally verified in the booking, payment and
 * working-hours test classes.
 */
class SecurityMatrixIntegrationTest extends IntegrationTestSupport {

    @Test
    void newCustomerEndpointsRequireAuthentication() throws Exception {

        mockMvc.perform(get("/api/v1/customer/dashboard"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/customer/services"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/customer/services/1"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/reference/provinces"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/reference/cities").param("provinceId", "1"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/reference/service-categories"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/reference/service-audiences"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/providers/1/availability")
                        .contentType(JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/bookings/quotes")
                        .contentType(JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/bookings/1/payment-attempts")
                        .contentType(JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/bookings/1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void customerEndpointsRejectProviderAndAdminRoles() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String providerToken = login(provider.email(), provider.password());

        TestAccount admin = createAdminAccount();
        String adminToken = login(admin.email(), admin.password());

        for (String token : new String[]{providerToken, adminToken}) {

            mockMvc.perform(get("/api/v1/customer/dashboard")
                            .header("Authorization", bearer(token)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/customer/services")
                            .header("Authorization", bearer(token)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/reference/provinces")
                            .header("Authorization", bearer(token)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/v1/providers/1/availability")
                            .contentType(JSON).content("{}")
                            .header("Authorization", bearer(token)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/v1/bookings/quotes")
                            .contentType(JSON).content("{}")
                            .header("Authorization", bearer(token)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/v1/bookings/1/payment-attempts")
                            .contentType(JSON).content("{}")
                            .header("Authorization", bearer(token)))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/v1/bookings/1")
                            .header("Authorization", bearer(token)))
                    .andExpect(status().isForbidden());
        }
    }

    @Test
    void customerCanAccessCustomerEndpoints() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        mockMvc.perform(get("/api/v1/customer/dashboard")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/customer/services")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/reference/provinces")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/reference/service-audiences")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk());
    }

    @Test
    void workingHoursEndpointsRequireProviderRole() throws Exception {

        mockMvc.perform(get("/api/v1/provider/working-hours"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/provider/working-hours")
                        .contentType(JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/v1/provider/working-hours/1")
                        .contentType(JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/v1/provider/working-hours/1"))
                .andExpect(status().isUnauthorized());

        TestAccount customer = createCustomerAccount();
        String customerToken = login(customer.email(), customer.password());

        mockMvc.perform(get("/api/v1/provider/working-hours")
                        .header("Authorization", bearer(customerToken)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/provider/working-hours")
                        .contentType(JSON).content("{}")
                        .header("Authorization", bearer(customerToken)))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/provider/working-hours/1")
                        .contentType(JSON).content("{}")
                        .header("Authorization", bearer(customerToken)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/v1/provider/working-hours/1")
                        .header("Authorization", bearer(customerToken)))
                .andExpect(status().isForbidden());

        TestAccount admin = createAdminAccount();
        String adminToken = login(admin.email(), admin.password());

        mockMvc.perform(get("/api/v1/provider/working-hours")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isForbidden());
    }

    @Test
    void providerCanAccessWorkingHoursButNotCustomerEndpoints()
            throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        mockMvc.perform(get("/api/v1/provider/working-hours")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/customer/dashboard")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminEndpointsRemainAdminOnly() throws Exception {

        TestAccount customer = createCustomerAccount();
        String customerToken = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        String providerToken = login(provider.email(), provider.password());

        mockMvc.perform(get("/api/admin/providers/pending")
                        .header("Authorization", bearer(customerToken)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/providers/pending")
                        .header("Authorization", bearer(providerToken)))
                .andExpect(status().isForbidden());

        TestAccount admin = createAdminAccount();
        String adminToken = login(admin.email(), admin.password());

        mockMvc.perform(get("/api/admin/providers/pending")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk());
    }
}
