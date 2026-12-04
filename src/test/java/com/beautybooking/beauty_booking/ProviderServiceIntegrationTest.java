
package com.beautybooking.beauty_booking;

import com.beautybooking.beauty_booking.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProviderServiceIntegrationTest extends IntegrationTestSupport {

    private static final String BASE = "/api/v1/provider/services";

    // ---------- listing ----------

    @Test
    void listReturnsOnlyOwnServices() throws Exception {

        TestProvider owner = createProvider("APPROVED");
        TestProvider other = createProvider("APPROVED");

        insertService(owner.providerId(), "Haircut", 100_000, 30, true);
        insertService(owner.providerId(), "Massage", 200_000, 60, true);
        insertService(other.providerId(), "Other", 300_000, 45, true);

        mockMvc.perform(get(BASE)
                        .header("Authorization",
                                bearer(login(owner.email(), owner.password()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[*].serviceName", hasItem("Haircut")))
                .andExpect(jsonPath("$[*].serviceName", hasItem("Massage")));
    }

    @Test
    void keywordFiltersServicesByName() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        insertService(provider.providerId(), "Haircut", 100_000, 30, true);
        insertService(provider.providerId(), "Massage", 200_000, 60, true);

        mockMvc.perform(get(BASE)
                        .param("keyword", "hair")
                        .header("Authorization",
                                bearer(login(provider.email(), provider.password()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].serviceName").value("Haircut"));
    }

    // ---------- creation ----------

    @Test
    void pendingProviderCreatesDraftService() throws Exception {

        TestProvider provider = createProvider("PENDING");
        String token = login(provider.email(), provider.password());

        create(token, "Haircut", 100_000, 30, "hair")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.isActive").value(false))
                .andExpect(jsonPath("$.categoryId").value("hair"))
                .andExpect(jsonPath("$.categoryName").value("مو"));
    }

    @Test
    void approvedProviderCreatesPublishedService() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        create(token, "Haircut", 100_000, 30, "hair")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.isActive").value(true));
    }

    @Test
    void duplicateNameIsRejected() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        insertService(provider.providerId(), "Haircut", 100_000, 30, true);

        create(token, "  haircut  ", 120_000, 30, "hair")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void databaseUniqueIndexBlocksDuplicatesAppCheckMisses()
            throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        // Leading/trailing spaces make the app-level exact-name check miss it,
        // so the case-insensitive, trimmed DB index must reject the insert.
        insertService(provider.providerId(), "  Haircut  ", 100_000, 30, true);

        create(token, "Haircut", 120_000, 30, "hair")
                .andExpect(status().isConflict());
    }

    @Test
    void unknownCategoryIsRejected() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        create(token, "Haircut", 100_000, 30, "does-not-exist")
                .andExpect(status().isBadRequest());
    }

    @Test
    void fractionalPriceIsRejected() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        mockMvc.perform(post(BASE)
                        .header("Authorization", bearer(token))
                        .contentType(JSON)
                        .content(json(servicePayload(
                                "Haircut",
                                new java.math.BigDecimal("100000.5"),
                                30,
                                "hair"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.price").exists());
    }

    @Test
    void nonPositivePriceIsRejected() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        create(token, "Free", 0, 30, "hair")
                .andExpect(status().isBadRequest());
    }

    @Test
    void outOfRangeDurationIsRejected() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        create(token, "Too short", 100_000, 4, "hair")
                .andExpect(status().isBadRequest());

        create(token, "Too long", 100_000, 601, "hair")
                .andExpect(status().isBadRequest());
    }

    @Test
    void missingFieldsAreRejected() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        mockMvc.perform(post(BASE)
                        .header("Authorization", bearer(token))
                        .contentType(JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.serviceName").exists())
                .andExpect(jsonPath("$.validationErrors.price").exists());
    }

    // ---------- reading and ownership ----------

    @Test
    void serviceOwnedByAnotherProviderIsHidden() throws Exception {

        TestProvider owner = createProvider("APPROVED");
        TestProvider other = createProvider("APPROVED");

        long serviceId = insertService(
                other.providerId(), "Secret", 100_000, 30, true
        );

        mockMvc.perform(get(BASE + "/" + serviceId)
                        .header("Authorization",
                                bearer(login(owner.email(), owner.password()))))
                .andExpect(status().isNotFound());
    }

    // ---------- update ----------

    @Test
    void updateChangesAllEditableFields() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        long serviceId = insertService(
                provider.providerId(), "Old", 100_000, 30, true
        );

        Map<String, Object> patchBody = new LinkedHashMap<>();
        patchBody.put("serviceName", "New name");
        patchBody.put("price", 250_000);
        patchBody.put("durationMinutes", 45);
        patchBody.put("categoryId", "beauty");

        mockMvc.perform(patch(BASE + "/" + serviceId)
                        .header("Authorization", bearer(token))
                        .contentType(JSON)
                        .content(json(patchBody)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serviceName").value("New name"))
                .andExpect(jsonPath("$.price").value(250_000))
                .andExpect(jsonPath("$.durationMinutes").value(45))
                .andExpect(jsonPath("$.categoryId").value("beauty"));

        flushAndClear();

        assertEquals("New name", serviceName(serviceId));
    }

    @Test
    void updateToDuplicateNameIsRejected() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        insertService(provider.providerId(), "First", 100_000, 30, true);
        long secondId = insertService(
                provider.providerId(), "Second", 100_000, 30, true
        );

        mockMvc.perform(patch(BASE + "/" + secondId)
                        .header("Authorization", bearer(token))
                        .contentType(JSON)
                        .content(json(Map.of("serviceName", "first"))))
                .andExpect(status().isConflict());
    }

    @Test
    void emptyPatchIsRejected() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        long serviceId = insertService(
                provider.providerId(), "Haircut", 100_000, 30, true
        );

        mockMvc.perform(patch(BASE + "/" + serviceId)
                        .header("Authorization", bearer(token))
                        .contentType(JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    // ---------- publish workflow ----------

    @Test
    void pendingProviderCannotPublishDraft() throws Exception {

        TestProvider provider = createProvider("PENDING");
        String token = login(provider.email(), provider.password());

        long serviceId = insertService(
                provider.providerId(), "Draft", 100_000, 30, false
        );

        mockMvc.perform(patch(BASE + "/" + serviceId)
                        .header("Authorization", bearer(token))
                        .contentType(JSON)
                        .content(json(Map.of("isActive", true))))
                .andExpect(status().isForbidden());

        assertFalse(serviceIsActive(serviceId));
    }

    @Test
    void approvedProviderPublishesAndUnpublishes() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        long serviceId = insertService(
                provider.providerId(), "Draft", 100_000, 30, false
        );

        mockMvc.perform(patch(BASE + "/" + serviceId)
                        .header("Authorization", bearer(token))
                        .contentType(JSON)
                        .content(json(Map.of("isActive", true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(true));

        assertTrue(serviceIsActive(serviceId));

        mockMvc.perform(patch(BASE + "/" + serviceId)
                        .header("Authorization", bearer(token))
                        .contentType(JSON)
                        .content(json(Map.of("isActive", false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(false));

        assertFalse(serviceIsActive(serviceId));
    }

    // ---------- deletion ----------

    @Test
    void deleteRemovesService() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        long serviceId = insertService(
                provider.providerId(), "Haircut", 100_000, 30, true
        );

        mockMvc.perform(delete(BASE + "/" + serviceId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());

        flushAndClear();

        assertEquals(0, count(
                "SELECT count(*) FROM public.services WHERE service_id = ?",
                serviceId
        ));
    }

    @Test
    void deleteCascadesPortfolioRows() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        long serviceId = insertService(
                provider.providerId(), "Haircut", 100_000, 30, true
        );

        jdbc.update(
                """
                INSERT INTO public.service_portfolio_items
                    (service_id, image_url, description)
                VALUES (?, ?, ?)
                """,
                serviceId,
                "/api/public/provider-images/" + java.util.UUID.randomUUID() + ".png",
                "sample"
        );

        mockMvc.perform(delete(BASE + "/" + serviceId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());

        flushAndClear();

        assertEquals(0, count(
                "SELECT count(*) FROM public.service_portfolio_items "
                        + "WHERE service_id = ?",
                serviceId
        ));
    }

    // ---------- authorization ----------

    @Test
    void customerCannotAccessProviderServices() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        mockMvc.perform(get(BASE)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isForbidden());
    }

    @Test
    void unauthenticatedRequestIsRejected() throws Exception {

        mockMvc.perform(get(BASE))
                .andExpect(status().isUnauthorized());
    }

    // ---------- categories ----------

    @Test
    void providerCanListSeededCategories() throws Exception {

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        mockMvc.perform(get("/api/v1/provider/service-categories")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id", hasItem("hair")))
                .andExpect(jsonPath("$.items[*].id", hasItem("beauty")));
    }

    @Test
    void customerCannotListProviderCategories() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        mockMvc.perform(get("/api/v1/provider/service-categories")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isForbidden());
    }

    // ---------- helpers ----------

    private ResultActions create(
            String token,
            String name,
            long price,
            int duration,
            String category
    ) throws Exception {
        return mockMvc.perform(post(BASE)
                .header("Authorization", bearer(token))
                .contentType(JSON)
                .content(json(servicePayload(
                        name, price, duration, category
                ))));
    }

    private Map<String, Object> servicePayload(
            String name,
            Object price,
            int duration,
            String category
    ) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("serviceName", name);
        body.put("price", price);
        body.put("durationMinutes", duration);
        body.put("categoryId", category);
        return body;
    }
}
