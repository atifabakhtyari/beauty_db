
package com.beautybooking.beauty_booking;

import com.beautybooking.beauty_booking.entity.User;
import com.beautybooking.beauty_booking.repository.UserRepository;
import com.beautybooking.beauty_booking.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SecurityIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private UserRepository userRepository;

    @Test
    void unauthenticatedRequestReturnsApiErrorShape() throws Exception {

        mockMvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").isString())
                .andExpect(jsonPath("$.message").isString())
                .andExpect(jsonPath("$.path").value("/api/me"))
                .andExpect(jsonPath("$.timestamp").isString());
    }

    @Test
    void invalidTokenIsRejected() throws Exception {

        mockMvc.perform(get("/api/me")
                        .header("Authorization", "Bearer not.a.token"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void customerCannotAccessAdminEndpoints() throws Exception {

        TestAccount customer = createCustomerAccount();

        mockMvc.perform(get("/api/admin/providers/pending")
                        .header("Authorization",
                                bearer(login(customer.email(),
                                        customer.password()))))
                .andExpect(status().isForbidden());
    }

    @Test
    void providerCannotAccessAdminEndpoints() throws Exception {

        TestProvider provider = createProvider("APPROVED");

        mockMvc.perform(get("/api/admin/providers/pending")
                        .header("Authorization",
                                bearer(login(provider.email(),
                                        provider.password()))))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanAccessAdminEndpoints() throws Exception {

        TestAccount admin = createAdminAccount();

        mockMvc.perform(get("/api/admin/providers/pending")
                        .header("Authorization",
                                bearer(login(admin.email(),
                                        admin.password()))))
                .andExpect(status().isOk());
    }

    @Test
    void customerCannotAccessProviderEndpoints() throws Exception {

        TestAccount customer = createCustomerAccount();

        mockMvc.perform(get("/api/v1/provider/services")
                        .header("Authorization",
                                bearer(login(customer.email(),
                                        customer.password()))))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCannotAccessProviderServiceManagement() throws Exception {

        // دسترسی مدیر به دسته‌بندی‌ها نباید به مدیریت خدمات ارائه‌دهنده
        // گسترش پیدا کند؛ این عملیات همچنان مخصوص PROVIDER است.
        TestAccount admin = createAdminAccount();

        mockMvc.perform(get("/api/v1/provider/services")
                        .header("Authorization",
                                bearer(login(admin.email(),
                                        admin.password()))))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanReadServiceCategories() throws Exception {

        TestAccount admin = createAdminAccount();

        mockMvc.perform(get("/api/v1/provider/service-categories")
                        .header("Authorization",
                                bearer(login(admin.email(),
                                        admin.password()))))
                .andExpect(status().isOk());
    }

    @Test
    void publicProviderProfileNeedsNoToken() throws Exception {

        TestProvider provider = createProvider("APPROVED");

        mockMvc.perform(get("/api/public/providers/"
                        + provider.providerId()))
                .andExpect(status().isOk());
    }

    @Test
    void swaggerDocsArePublic() throws Exception {

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk());
    }

    @Test
    void tokenForInactiveUserIsRejected() throws Exception {

        String email = uniqueEmail("inactive.token");
        insertUser(email, PASSWORD, "CUSTOMER", false, true);

        String token = tokenFor(email);

        mockMvc.perform(get("/api/me")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenForUnverifiedUserIsRejected() throws Exception {

        String email = uniqueEmail("unverified.token");
        insertUser(email, PASSWORD, "CUSTOMER", true, false);

        String token = tokenFor(email);

        mockMvc.perform(get("/api/me")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutWithoutBearerTokenIsRejected() throws Exception {

        mockMvc.perform(post("/api/auth/logout"))
                .andExpect(status().isUnauthorized());
    }

    private String tokenFor(String email) {

        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow();

        return jwtService.generateToken(user);
    }
}
