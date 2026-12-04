package com.beautybooking.beauty_booking;

import com.beautybooking.beauty_booking.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CustomerServiceDetailIntegrationTest extends IntegrationTestSupport {

    @Test
    void validServiceReturnsBookingReadyDetails() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        long serviceId = insertService(
                provider.providerId(), "Detail service", 400000, 60, true);

        Long audienceId = jdbc.queryForObject(
                "SELECT audience_id FROM public.service_audiences "
                        + "WHERE code = 'WOMEN'", Long.class);

        jdbc.update(
                """
                UPDATE public.services
                SET description = ?, image_url = ?, audience_id = ?
                WHERE service_id = ?
                """,
                "Service description", "/uploads/service.png",
                audienceId, serviceId);

        jdbc.update(
                """
                INSERT INTO public.service_portfolio_items
                    (service_id, image_url, description)
                VALUES (?, ?, ?)
                """,
                serviceId, "/uploads/portfolio.png", "Portfolio item");

        long imageId = insertGalleryImage(
                provider.providerId(), "SALON", 1);

        mockMvc.perform(
                        get("/api/v1/customer/services/{id}", serviceId)
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.serviceId").value((int) serviceId))
                .andExpect(jsonPath("$.serviceName").value("Detail service"))
                .andExpect(jsonPath("$.price").value(400000))
                .andExpect(jsonPath("$.durationMinutes").value(60))
                .andExpect(jsonPath("$.categoryId").value("hair"))
                .andExpect(jsonPath("$.audienceId").value(
                        audienceId.intValue()))
                .andExpect(jsonPath("$.provider.providerId")
                        .value((int) provider.providerId()))
                .andExpect(jsonPath("$.provider.contactPhone")
                        .value("09120000000"))
                .andExpect(jsonPath("$.portfolioImages.length()").value(1))
                .andExpect(jsonPath("$.galleryImages[*].imageId",
                        hasItem((int) imageId)));
    }

    @Test
    void missingServiceReturnsNotFound() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        mockMvc.perform(
                        get("/api/v1/customer/services/{id}", 99999999)
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isNotFound());
    }

    @Test
    void inactiveServiceIsNotVisible() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        long serviceId = insertService(
                provider.providerId(), "Hidden service", 100000, 30, false);

        mockMvc.perform(
                        get("/api/v1/customer/services/{id}", serviceId)
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isNotFound());
    }

    @Test
    void serviceOfPendingProviderIsNotVisible() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("PENDING");
        long serviceId = insertService(
                provider.providerId(), "Pending service", 100000, 30, true);

        mockMvc.perform(
                        get("/api/v1/customer/services/{id}", serviceId)
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isNotFound());
    }

    @Test
    void privateProviderInformationIsNotExposed() throws Exception {

        TestAccount customer = createCustomerAccount();
        String token = login(customer.email(), customer.password());

        TestProvider provider = createProvider("APPROVED");
        long serviceId = insertService(
                provider.providerId(), "Privacy service", 100000, 30, true);

        String body = mockMvc.perform(
                        get("/api/v1/customer/services/{id}", serviceId)
                                .header("Authorization", bearer(token))
                )
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

        assertFalse(body.contains(provider.email()),
                "Provider email must not be exposed");
        assertFalse(body.contains("password"),
                "Password data must not be exposed");
    }
}
