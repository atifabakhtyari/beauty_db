
package com.beautybooking.beauty_booking;

import com.beautybooking.beauty_booking.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ServiceCategoryIntegrationTest extends IntegrationTestSupport {

    private static final String BASE = "/api/v1/provider/service-categories";

    // ---------- creation ----------

    @Test
    void adminCreatesCategoryAndProviderReadsItThroughExistingGet()
            throws Exception {

        TestAccount admin = createAdminAccount();
        String adminToken = login(admin.email(), admin.password());

        String categoryId = newCategoryId();
        String categoryName = "دسته تست " + categoryId;

        mockMvc.perform(post(BASE)
                        .header("Authorization", bearer(adminToken))
                        .contentType(JSON)
                        .content(json(Map.of(
                                "id", categoryId,
                                "name", categoryName
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(categoryId))
                .andExpect(jsonPath("$.name").value(categoryName));

        flushAndClear();

        // ذخیره واقعی در PostgreSQL
        assertEquals(1, count(
                "SELECT count(*) FROM public.service_categories "
                        + "WHERE id = ? AND name = ?",
                categoryId,
                categoryName
        ));

        // مسیر GET قبلی باید دسته‌بندی جدید را برگرداند
        TestProvider provider = createProvider("APPROVED");
        String providerToken = login(provider.email(), provider.password());

        mockMvc.perform(get(BASE)
                        .header("Authorization", bearer(providerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id", hasItem(categoryId)))
                .andExpect(jsonPath("$.items[*].name", hasItem(categoryName)))
                .andExpect(jsonPath("$.items[*].id", hasItem("hair")))
                .andExpect(jsonPath("$.items[*].id", hasItem("beauty")));
    }

    @Test
    void nameIsTrimmedBeforeSaving() throws Exception {

        String categoryId = newCategoryId();

        mockMvc.perform(post(BASE)
                        .header("Authorization", bearer(adminToken()))
                        .contentType(JSON)
                        .content(json(Map.of(
                                "id", categoryId,
                                "name", "  آرایش  "
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("آرایش"));

        flushAndClear();

        assertEquals("آرایش", jdbc.queryForObject(
                "SELECT name FROM public.service_categories WHERE id = ?",
                String.class,
                categoryId
        ));
    }

    // ---------- duplicates ----------

    @Test
    void duplicateIdIsRejected() throws Exception {

        String token = adminToken();
        String categoryId = newCategoryId();

        createCategory(token, categoryId, "دسته اول")
                .andExpect(status().isCreated());

        createCategory(token, categoryId, "دسته دوم")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void duplicateNameIsRejectedIgnoringCaseAndWhitespace() throws Exception {

        String token = adminToken();

        createCategory(token, newCategoryId(), "Nail Art")
                .andExpect(status().isCreated());

        createCategory(token, newCategoryId(), "  nail art  ")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void duplicateOfSeededCategoryNameIsRejected() throws Exception {

        createCategory(adminToken(), newCategoryId(), "  مو  ")
                .andExpect(status().isConflict());
    }

    // ---------- validation ----------

    @Test
    void invalidIdFormatIsRejected() throws Exception {

        mockMvc.perform(post(BASE)
                        .header("Authorization", bearer(adminToken()))
                        .contentType(JSON)
                        .content(json(Map.of(
                                "id", "Not A Slug!",
                                "name", "دسته"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.id").exists());
    }

    @Test
    void blankNameIsRejected() throws Exception {

        mockMvc.perform(post(BASE)
                        .header("Authorization", bearer(adminToken()))
                        .contentType(JSON)
                        .content(json(Map.of(
                                "id", newCategoryId(),
                                "name", "   "
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.name").exists());
    }

    @Test
    void missingFieldsAreRejected() throws Exception {

        mockMvc.perform(post(BASE)
                        .header("Authorization", bearer(adminToken()))
                        .contentType(JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.id").exists())
                .andExpect(jsonPath("$.validationErrors.name").exists());
    }

    @Test
    void tooLongNameIsRejected() throws Exception {

        mockMvc.perform(post(BASE)
                        .header("Authorization", bearer(adminToken()))
                        .contentType(JSON)
                        .content(json(Map.of(
                                "id", newCategoryId(),
                                "name", "x".repeat(101)
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.name").exists());
    }

    @Test
    void tooLongIdIsRejected() throws Exception {

        mockMvc.perform(post(BASE)
                        .header("Authorization", bearer(adminToken()))
                        .contentType(JSON)
                        .content(json(Map.of(
                                "id", "a".repeat(51),
                                "name", "دسته"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.id").exists());
    }

    // ---------- authorization ----------

    @Test
    void providerCannotCreateCategory() throws Exception {

        TestProvider provider = createProvider("APPROVED");

        createCategory(
                login(provider.email(), provider.password()),
                newCategoryId(),
                "دسته"
        ).andExpect(status().isForbidden());
    }

    @Test
    void customerCannotCreateCategory() throws Exception {

        TestAccount customer = createCustomerAccount();

        createCategory(
                login(customer.email(), customer.password()),
                newCategoryId(),
                "دسته"
        ).andExpect(status().isForbidden());
    }

    @Test
    void unauthenticatedCreateIsRejected() throws Exception {

        mockMvc.perform(post(BASE)
                        .contentType(JSON)
                        .content(json(Map.of(
                                "id", newCategoryId(),
                                "name", "دسته"
                        ))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    // ---------- existing GET must keep working ----------

    @Test
    void adminCanListCategories() throws Exception {

        mockMvc.perform(get(BASE)
                        .header("Authorization", bearer(adminToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id", hasItem("hair")))
                .andExpect(jsonPath("$.items[*].id", hasItem("beauty")));
    }

    @Test
    void providerCanStillListSeededCategories() throws Exception {

        TestProvider provider = createProvider("APPROVED");

        mockMvc.perform(get(BASE)
                        .header("Authorization",
                                bearer(login(provider.email(),
                                        provider.password()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id", hasItem("hair")))
                .andExpect(jsonPath("$.items[*].id", hasItem("beauty")))
                .andExpect(jsonPath("$.items[*].name", hasItem("مو")))
                .andExpect(jsonPath("$.items[*].name", hasItem("زیبایی")));
    }

    @Test
    void customerCannotListCategories() throws Exception {

        TestAccount customer = createCustomerAccount();

        mockMvc.perform(get(BASE)
                        .header("Authorization",
                                bearer(login(customer.email(),
                                        customer.password()))))
                .andExpect(status().isForbidden());
    }

    @Test
    void unauthenticatedReadIsRejected() throws Exception {

        mockMvc.perform(get(BASE))
                .andExpect(status().isUnauthorized());
    }

    // ---------- helpers ----------

    private String adminToken() throws Exception {

        TestAccount admin = createAdminAccount();
        return login(admin.email(), admin.password());
    }

    private ResultActions createCategory(
            String token,
            String id,
            String name
    ) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", id);
        body.put("name", name);

        return mockMvc.perform(post(BASE)
                .header("Authorization", bearer(token))
                .contentType(JSON)
                .content(json(body)));
    }

    private String newCategoryId() {
        return "cat" + UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 12);
    }
}
