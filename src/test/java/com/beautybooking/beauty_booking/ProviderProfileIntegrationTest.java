
package com.beautybooking.beauty_booking;

import com.beautybooking.beauty_booking.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProviderProfileIntegrationTest extends IntegrationTestSupport {

    private static final String CREATE = "/api/provider/profile";

    @Test
    void createProfileStartsAsPendingAndOwnedByAuthenticatedUser()
            throws Exception {

        TestAccount account = createProviderUser();
        String token = login(account.email(), account.password());

        mockMvc.perform(post(CREATE)
                        .header("Authorization", bearer(token))
                        .contentType(JSON)
                        .content(json(profilePayload("Test Salon"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.providerName").value("Test Salon"))
                .andExpect(jsonPath("$.approvalStatus").value("PENDING"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.userId")
                        .value((int) account.userId()));

        flushAndClear();

        Long storedUserId = jdbc.queryForObject(
                "SELECT user_id FROM public.providers "
                        + "WHERE provider_name = ?",
                Long.class,
                "Test Salon"
        );

        assertEquals(account.userId(), storedUserId);
    }

    @Test
    void secondProfileForSameUserIsRejected() throws Exception {

        TestAccount account = createProviderUser();
        String token = login(account.email(), account.password());

        mockMvc.perform(post(CREATE)
                        .header("Authorization", bearer(token))
                        .contentType(JSON)
                        .content(json(profilePayload("First"))))
                .andExpect(status().isCreated());

        mockMvc.perform(post(CREATE)
                        .header("Authorization", bearer(token))
                        .contentType(JSON)
                        .content(json(profilePayload("Second"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void profileIsReadableOnVersionedPath() throws Exception {

        TestAccount account = createProviderUser();
        String token = login(account.email(), account.password());

        MvcResult created = mockMvc.perform(post(CREATE)
                        .header("Authorization", bearer(token))
                        .contentType(JSON)
                        .content(json(profilePayload("Salon"))))
                .andExpect(status().isCreated())
                .andReturn();

        long providerId = readJson(created).path("providerId").asLong();

        mockMvc.perform(get("/api/v1/provider/profile")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.providerId")
                        .value((int) providerId));
    }

    @Test
    void legacyProfileMePathNoLongerExists() throws Exception {

        TestAccount account = createProviderUser();
        String token = login(account.email(), account.password());

        mockMvc.perform(post(CREATE)
                        .header("Authorization", bearer(token))
                        .contentType(JSON)
                        .content(json(profilePayload("Salon"))))
                .andExpect(status().isCreated());

        // مسیر قدیمی حذف شده است؛ فقط مسیر نسخه‌دار پاسخ می‌دهد.
        mockMvc.perform(get("/api/provider/profile/me")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isNotFound());
    }

    @Test
    void missingProfileReturns404() throws Exception {

        TestAccount account = createProviderUser();
        String token = login(account.email(), account.password());

        mockMvc.perform(get("/api/v1/provider/profile")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isNotFound());
    }

    @Test
    void customerCannotCreateOrReadProviderProfile() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        mockMvc.perform(post(CREATE)
                        .header("Authorization", bearer(token))
                        .contentType(JSON)
                        .content(json(profilePayload("Salon"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/provider/profile")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isForbidden());
    }

    @Test
    void unauthenticatedProfileReadIsRejected() throws Exception {

        mockMvc.perform(get("/api/v1/provider/profile"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void unauthenticatedRequestIsRejected() throws Exception {

        mockMvc.perform(post(CREATE)
                        .contentType(JSON)
                        .content(json(profilePayload("Salon"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invalidPayloadIsRejected() throws Exception {

        TestAccount account = createProviderUser();
        String token = login(account.email(), account.password());

        mockMvc.perform(post(CREATE)
                        .header("Authorization", bearer(token))
                        .contentType(JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.providerName")
                        .exists())
                .andExpect(jsonPath("$.validationErrors.providerType")
                        .exists());
    }

    @Test
    void clientSuppliedUserIdIsIgnored() throws Exception {

        TestAccount account = createProviderUser();
        String token = login(account.email(), account.password());

        Map<String, Object> payload = profilePayload("Salon");
        payload.put("userId", 999999999);

        mockMvc.perform(post(CREATE)
                        .header("Authorization", bearer(token))
                        .contentType(JSON)
                        .content(json(payload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.userId")
                        .value((int) account.userId()));
    }

    @Test
    void profileFieldsAreTrimmed() throws Exception {

        TestAccount account = createProviderUser();
        String token = login(account.email(), account.password());

        Map<String, Object> payload = profilePayload("  Trimmed Salon  ");
        payload.put("city", "  Tehran  ");

        mockMvc.perform(post(CREATE)
                        .header("Authorization", bearer(token))
                        .contentType(JSON)
                        .content(json(payload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.providerName").value("Trimmed Salon"))
                .andExpect(jsonPath("$.city").value("Tehran"));
    }

    // ---------- helpers ----------

    private Map<String, Object> profilePayload(String providerName) {

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("providerName", providerName);
        body.put("providerType", "HAIR_SALON");
        body.put("city", "Tehran");
        body.put("neighborhood", "Valiasr");
        body.put("address", "Street 1");
        body.put("contactPhone", "09120000000");
        body.put("introduction", "intro");
        body.put("instagramUrl", "https://instagram.com/salon");
        return body;
    }
}
