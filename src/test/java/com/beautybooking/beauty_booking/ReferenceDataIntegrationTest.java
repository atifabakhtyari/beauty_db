package com.beautybooking.beauty_booking;

import com.beautybooking.beauty_booking.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReferenceDataIntegrationTest extends IntegrationTestSupport {

    @Test
    void provincesAreReturnedFromDatabase() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        mockMvc.perform(
                        get("/api/v1/reference/provinces")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()",
                        greaterThanOrEqualTo(31)))
                .andExpect(jsonPath("$[*].provinceId", hasItem(1)))
                .andExpect(jsonPath("$[*].name", hasItem("تهران")));
    }

    @Test
    void citiesAreFilteredByProvince() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        mockMvc.perform(
                        get("/api/v1/reference/cities")
                                .param("provinceId", "1")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()", greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$[*].provinceId", everyItem(is(1))))
                .andExpect(jsonPath("$[*].name", hasItem("تهران")));
    }

    @Test
    void nonexistentProvinceReturnsNotFound() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        mockMvc.perform(
                        get("/api/v1/reference/cities")
                                .param("provinceId", "999999")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isNotFound());
    }

    @Test
    void missingProvinceParameterReturnsBadRequest() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        mockMvc.perform(
                        get("/api/v1/reference/cities")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isBadRequest());
    }

    @Test
    void serviceCategoriesIncludeExistingRecords() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        mockMvc.perform(
                        get("/api/v1/reference/service-categories")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem("hair")))
                .andExpect(jsonPath("$[*].id", hasItem("beauty")));
    }

    @Test
    void serviceAudiencesAreReturned() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        mockMvc.perform(
                        get("/api/v1/reference/service-audiences")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[*].code", hasItem("WOMEN")))
                .andExpect(jsonPath("$[*].code", hasItem("MEN")))
                .andExpect(jsonPath("$[*].code", hasItem("CHILDREN")));
    }

    @Test
    void referenceEndpointsRequireCustomerRole() throws Exception {

        mockMvc.perform(get("/api/v1/reference/provinces"))
                .andExpect(status().isUnauthorized());

        TestProvider provider = createProvider("APPROVED");
        String token = login(provider.email(), provider.password());

        mockMvc.perform(
                        get("/api/v1/reference/provinces")
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isForbidden());
    }
}
