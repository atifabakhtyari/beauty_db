
package com.beautybooking.beauty_booking;

import com.beautybooking.beauty_booking.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminWorkflowIntegrationTest extends IntegrationTestSupport {

    private static final String BASE = "/api/admin/providers";

    // ---------- listing ----------

    @Test
    void pendingListReturnsOnlyPendingProviders() throws Exception {

        createProvider("PENDING");
        createProvider("APPROVED");
        createProvider("REJECTED");

        mockMvc.perform(get(BASE + "/pending")
                        .header("Authorization",
                                bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].approvalStatus").value("PENDING"));
    }

    @Test
    void nonAdminCannotListPendingProviders() throws Exception {

        TestProvider provider = createProvider("PENDING");
        TestAccount customer = createCustomerAccount();

        mockMvc.perform(get(BASE + "/pending")
                        .header("Authorization",
                                bearer(login(provider.email(),
                                        provider.password()))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get(BASE + "/pending")
                        .header("Authorization",
                                bearer(login(customer.email(),
                                        customer.password()))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get(BASE + "/pending"))
                .andExpect(status().isUnauthorized());
    }

    // ---------- approval ----------

    @Test
    void approvePendingProviderActivatesIt() throws Exception {

        TestProvider provider = createProvider("PENDING");

        mockMvc.perform(put(BASE + "/" + provider.providerId() + "/approve")
                        .header("Authorization",
                                bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalStatus").value("APPROVED"))
                .andExpect(jsonPath("$.active").value(true));

        flushAndClear();

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT approval_status, is_active FROM public.providers "
                        + "WHERE provider_id = ?",
                provider.providerId()
        );

        assertEquals("APPROVED", row.get("approval_status"));
        assertEquals(true, row.get("is_active"));
    }

    @Test
    void approvingAnAlreadyApprovedProviderIsRejected() throws Exception {

        TestProvider provider = createProvider("APPROVED");

        mockMvc.perform(put(BASE + "/" + provider.providerId() + "/approve")
                        .header("Authorization",
                                bearer(adminToken())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void approvingARejectedProviderIsRejected() throws Exception {

        TestProvider provider = createProvider("REJECTED", false, true);

        mockMvc.perform(put(BASE + "/" + provider.providerId() + "/approve")
                        .header("Authorization",
                                bearer(adminToken())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void approvingMissingProviderReturns404() throws Exception {

        mockMvc.perform(put(BASE + "/999999999/approve")
                        .header("Authorization",
                                bearer(adminToken())))
                .andExpect(status().isNotFound());
    }

    // ---------- rejection ----------

    @Test
    void rejectingPendingProviderDeactivatesItsServices() throws Exception {

        TestProvider provider = createProvider("PENDING");
        long serviceId = insertService(
                provider.providerId(), "Haircut", 100_000, 30, true
        );

        mockMvc.perform(put(BASE + "/" + provider.providerId() + "/reject")
                        .header("Authorization",
                                bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalStatus").value("REJECTED"))
                .andExpect(jsonPath("$.active").value(false));

        flushAndClear();

        assertFalse(serviceIsActive(serviceId));
    }

    @Test
    void rejectingApprovedProviderDeactivatesItsServices() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        long serviceId = insertService(
                provider.providerId(), "Haircut", 100_000, 30, true
        );

        mockMvc.perform(put(BASE + "/" + provider.providerId() + "/reject")
                        .header("Authorization",
                                bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalStatus").value("REJECTED"));

        flushAndClear();

        assertFalse(serviceIsActive(serviceId));
    }

    @Test
    void rejectingAnAlreadyRejectedProviderIsRejected() throws Exception {

        TestProvider provider = createProvider("REJECTED", false, true);

        mockMvc.perform(put(BASE + "/" + provider.providerId() + "/reject")
                        .header("Authorization",
                                bearer(adminToken())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectingMissingProviderReturns404() throws Exception {

        mockMvc.perform(put(BASE + "/999999999/reject")
                        .header("Authorization",
                                bearer(adminToken())))
                .andExpect(status().isNotFound());
    }

    // ---------- publish policy ----------

    @Test
    void approvalDoesNotAutomaticallyPublishDrafts() throws Exception {

        TestProvider provider = createProvider("PENDING");
        long serviceId = insertService(
                provider.providerId(), "Draft", 100_000, 30, false
        );

        mockMvc.perform(put(BASE + "/" + provider.providerId() + "/approve")
                        .header("Authorization",
                                bearer(adminToken())))
                .andExpect(status().isOk());

        flushAndClear();

        assertFalse(serviceIsActive(serviceId));
    }

    @Test
    void afterApprovalProviderCanPublishDraft() throws Exception {

        TestProvider provider = createProvider("PENDING");
        long serviceId = insertService(
                provider.providerId(), "Draft", 100_000, 30, false
        );

        mockMvc.perform(put(BASE + "/" + provider.providerId() + "/approve")
                        .header("Authorization",
                                bearer(adminToken())))
                .andExpect(status().isOk());

        flushAndClear();

        String token = login(provider.email(), provider.password());

        mockMvc.perform(patch(
                        "/api/v1/provider/services/" + serviceId)
                        .header("Authorization", bearer(token))
                        .contentType(JSON)
                        .content(json(Map.of("isActive", true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(true));

        assertTrue(serviceIsActive(serviceId));
    }

    // ---------- helpers ----------

    private String adminToken() throws Exception {
        TestAccount admin = createAdminAccount();
        return login(admin.email(), admin.password());
    }
}
