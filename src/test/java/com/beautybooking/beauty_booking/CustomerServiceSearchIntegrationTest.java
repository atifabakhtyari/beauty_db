package com.beautybooking.beauty_booking;

import com.beautybooking.beauty_booking.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CustomerServiceSearchIntegrationTest extends IntegrationTestSupport {

    @Test
    void searchReturnsOnlyBookableServicesOfEligibleProviders()
            throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider approved = createProvider("APPROVED");
        long visible = insertService(
                approved.providerId(), "Visible service", 200000, 45, true);

        TestProvider pending = createProvider("PENDING");
        long pendingProviderService = insertService(
                pending.providerId(), "Pending provider service",
                200000, 45, true);

        long inactive = insertService(
                approved.providerId(), "Inactive service", 200000, 45, false);

        mockMvc.perform(
                        get("/api/v1/customer/services")
                                .param("size", "50")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].serviceId",
                        hasItem((int) visible)))
                .andExpect(jsonPath("$.items[*].serviceId",
                        not(hasItem((int) pendingProviderService))))
                .andExpect(jsonPath("$.items[*].serviceId",
                        not(hasItem((int) inactive))))
                .andExpect(jsonPath("$.items[*].providerId",
                        everyItem(is((int) approved.providerId()))));
    }

    @Test
    void keywordAndProviderNameFiltersAreApplied() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        jdbc.update("UPDATE public.providers SET provider_name = ? "
                + "WHERE provider_id = ?", "Keratin House", provider.providerId());

        long keratin = insertService(
                provider.providerId(), "Keratin treatment", 500000, 60, true);
        long other = insertService(
                provider.providerId(), "Haircut", 150000, 30, true);

        mockMvc.perform(
                        get("/api/v1/customer/services")
                                .param("keyword", "keratin")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].serviceId",
                        hasItem((int) keratin)))
                .andExpect(jsonPath("$.items[*].serviceId",
                        not(hasItem((int) other))));

        mockMvc.perform(
                        get("/api/v1/customer/services")
                                .param("providerName", "Keratin House")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].serviceId",
                        hasItem((int) keratin)));
    }

    @Test
    void categoryAudienceAndPriceFiltersAreApplied() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        long beauty = insertService(
                provider.providerId(), "Beauty service", 800000, 60, true);
        long cheap = insertService(
                provider.providerId(), "Cheap service", 100000, 30, true);

        jdbc.update(
                "UPDATE public.services SET category_id = 'beauty' "
                        + "WHERE service_id = ?", beauty);
        jdbc.update(
                """
                UPDATE public.services
                SET audience_id = (
                    SELECT audience_id FROM public.service_audiences
                    WHERE code = 'WOMEN'
                )
                WHERE service_id = ?
                """, beauty);
        jdbc.update(
                """
                UPDATE public.services
                SET audience_id = (
                    SELECT audience_id FROM public.service_audiences
                    WHERE code = 'MEN'
                )
                WHERE service_id = ?
                """, cheap);

        mockMvc.perform(
                        get("/api/v1/customer/services")
                                .param("categoryId", "beauty")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].serviceId",
                        hasItem((int) beauty)))
                .andExpect(jsonPath("$.items[*].serviceId",
                        not(hasItem((int) cheap))));

        mockMvc.perform(
                        get("/api/v1/customer/services")
                                .param("minPrice", "200000")
                                .param("maxPrice", "900000")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].serviceId",
                        hasItem((int) beauty)))
                .andExpect(jsonPath("$.items[*].serviceId",
                        not(hasItem((int) cheap))));

        Long womenAudience = jdbc.queryForObject(
                "SELECT audience_id FROM public.service_audiences "
                        + "WHERE code = 'WOMEN'", Long.class);

        mockMvc.perform(
                        get("/api/v1/customer/services")
                                .param("audienceId", String.valueOf(womenAudience))
                                .param("keyword", "service")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].serviceId",
                        hasItem((int) beauty)))
                .andExpect(jsonPath("$.items[*].serviceId",
                        not(hasItem((int) cheap))));
    }

    @Test
    void provinceAndCityFiltersUseStructuredCityWhenAvailable()
            throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        long tehranService = insertService(
                provider.providerId(), "Tehran service", 200000, 30, true);

        long tehranCityId = cityId("تهران");
        jdbc.update(
                "UPDATE public.providers SET city_id = ?, city = ? "
                        + "WHERE provider_id = ?",
                tehranCityId, "تهران", provider.providerId());

        TestProvider otherCity = createProvider("APPROVED");
        long otherService = insertService(
                otherCity.providerId(), "Other city service",
                200000, 30, true);

        mockMvc.perform(
                        get("/api/v1/customer/services")
                                .param("provinceId", "1")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].serviceId",
                        hasItem((int) tehranService)))
                .andExpect(jsonPath("$.items[*].serviceId",
                        not(hasItem((int) otherService))));

        mockMvc.perform(
                        get("/api/v1/customer/services")
                                .param("cityId", String.valueOf(tehranCityId))
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].serviceId",
                        hasItem((int) tehranService)));
    }

    @Test
    void paginationAndSortingWork() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        long first = insertService(
                provider.providerId(), "Paged A", 300000, 30, true);
        long second = insertService(
                provider.providerId(), "Paged B", 100000, 30, true);
        long third = insertService(
                provider.providerId(), "Paged C", 200000, 30, true);

        mockMvc.perform(
                        get("/api/v1/customer/services")
                                .param("page", "0")
                                .param("size", "2")
                                .param("sort", "price_asc")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].serviceId")
                        .value((int) second))
                .andExpect(jsonPath("$.items[1].serviceId")
                        .value((int) third));

        mockMvc.perform(
                        get("/api/v1/customer/services")
                                .param("page", "1")
                                .param("size", "2")
                                .param("sort", "price_asc")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].serviceId")
                        .value((int) first));
    }

    @Test
    void invalidSearchParametersReturnBadRequest() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        mockMvc.perform(
                        get("/api/v1/customer/services")
                                .param("size", "0")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isBadRequest());

        mockMvc.perform(
                        get("/api/v1/customer/services")
                                .param("page", "-1")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isBadRequest());

        mockMvc.perform(
                        get("/api/v1/customer/services")
                                .param("sort", "unknown")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isBadRequest());

        mockMvc.perform(
                        get("/api/v1/customer/services")
                                .param("minPrice", "500")
                                .param("maxPrice", "100")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isBadRequest());
    }

    @Test
    void unauthenticatedAndWrongRoleAreRejected() throws Exception {

        mockMvc.perform(get("/api/v1/customer/services"))
                .andExpect(status().isUnauthorized());

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        mockMvc.perform(
                        get("/api/v1/customer/services")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isForbidden());
    }
}
