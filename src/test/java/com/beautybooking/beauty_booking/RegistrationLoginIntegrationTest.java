
package com.beautybooking.beauty_booking;

import com.beautybooking.beauty_booking.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RegistrationLoginIntegrationTest extends IntegrationTestSupport {

    // ---------- registration ----------

    @Test
    void customerRegistrationCreatesInactiveUnverifiedUserAndSendsCode()
            throws Exception {

        String email = uniqueEmail("reg.customer");

        mockMvc.perform(post("/api/auth/register")
                        .contentType(JSON)
                        .content(json(customerPayload(email))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.age").value(30));

        flushAndClear();

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT is_active, email_verified FROM public.users "
                        + "WHERE email = ?",
                email
        );

        assertEquals(false, row.get("is_active"));
        assertEquals(false, row.get("email_verified"));

        String code = lastEmailedCode();

        String storedHash = jdbc.queryForObject(
                """
                SELECT ev.code_hash
                FROM public.email_verification_codes ev
                JOIN public.users u ON u.user_id = ev.user_id
                WHERE u.email = ?
                """,
                String.class,
                email
        );

        assertNotEquals(code, storedHash);
        assertTrue(storedHash.startsWith("$2"));
    }

    @Test
    void providerRegistrationDoesNotRequireAge() throws Exception {

        String email = uniqueEmail("reg.provider");

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("firstName", "Sara");
        payload.put("lastName", "Ahmadi");
        payload.put("email", email);
        payload.put("password", PASSWORD);
        payload.put("role", "PROVIDER");

        mockMvc.perform(post("/api/auth/register")
                        .contentType(JSON)
                        .content(json(payload)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("PROVIDER"))
                .andExpect(jsonPath("$.age").isEmpty());
    }

    @Test
    void duplicateEmailIsRejected() throws Exception {

        String email = uniqueEmail("duplicate");
        insertUser(email, PASSWORD, "CUSTOMER", true, true);

        mockMvc.perform(post("/api/auth/register")
                        .contentType(JSON)
                        .content(json(customerPayload(email))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void adminRoleCannotBeSelfRegistered() throws Exception {

        Map<String, Object> payload = customerPayload(
                uniqueEmail("reg.admin")
        );
        payload.put("role", "ADMIN");

        mockMvc.perform(post("/api/auth/register")
                        .contentType(JSON)
                        .content(json(payload)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void customerWithoutAgeIsRejected() throws Exception {

        Map<String, Object> payload = customerPayload(
                uniqueEmail("reg.noage")
        );
        payload.remove("age");

        mockMvc.perform(post("/api/auth/register")
                        .contentType(JSON)
                        .content(json(payload)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void providerWithAgeIsRejected() throws Exception {

        Map<String, Object> payload = customerPayload(
                uniqueEmail("reg.providerage")
        );
        payload.put("role", "PROVIDER");

        mockMvc.perform(post("/api/auth/register")
                        .contentType(JSON)
                        .content(json(payload)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void invalidEmailAndShortPasswordAreRejected() throws Exception {

        Map<String, Object> payload = customerPayload("not-an-email");
        payload.put("password", "short");

        mockMvc.perform(post("/api/auth/register")
                        .contentType(JSON)
                        .content(json(payload)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.email").exists())
                .andExpect(jsonPath("$.validationErrors.password").exists());
    }

    @Test
    void missingRequiredFieldsAreRejected() throws Exception {

        mockMvc.perform(post("/api/auth/register")
                        .contentType(JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.firstName").exists())
                .andExpect(jsonPath("$.validationErrors.email").exists());
    }

    // ---------- email verification ----------

    @Test
    void verifyEmailActivatesAccountAndAllowsLogin() throws Exception {

        String email = registerCustomer();
        String code = lastEmailedCode();

        mockMvc.perform(post("/api/auth/verify-email")
                        .contentType(JSON)
                        .content(json(Map.of(
                                "email", email,
                                "code", code
                        ))))
                .andExpect(status().isOk());

        flushAndClear();

        String token = login(email, PASSWORD);

        mockMvc.perform(get("/api/me")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));
    }

    @Test
    void wrongVerificationCodeIsRejected() throws Exception {

        String email = registerCustomer();
        String code = lastEmailedCode();
        String wrong = code.equals("000000") ? "111111" : "000000";

        mockMvc.perform(post("/api/auth/verify-email")
                        .contentType(JSON)
                        .content(json(Map.of(
                                "email", email,
                                "code", wrong
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void malformedVerificationCodeIsRejected() throws Exception {

        mockMvc.perform(post("/api/auth/verify-email")
                        .contentType(JSON)
                        .content(json(Map.of(
                                "email", "a@example.com",
                                "code", "12345"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.code").exists());
    }

    @Test
    void resendVerificationForUnknownEmailIsGeneric() throws Exception {

        int before = sentMessages.size();

        mockMvc.perform(post("/api/auth/resend-verification")
                        .contentType(JSON)
                        .content(json(Map.of(
                                "email", uniqueEmail("unknown")
                        ))))
                .andExpect(status().isOk());

        assertEquals(before, sentMessages.size());
    }

    // ---------- login ----------

    @Test
    void unverifiedUserCannotLoginAndGetsNewCode() throws Exception {

        String email = registerCustomer();
        int before = sentMessages.size();

        mockMvc.perform(post("/api/auth/login")
                        .contentType(JSON)
                        .content(json(Map.of(
                                "email", email,
                                "password", PASSWORD
                        ))))
                .andExpect(status().isForbidden());

        assertTrue(sentMessages.size() > before);
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {

        TestAccount user = createCustomerAccount();

        mockMvc.perform(post("/api/auth/login")
                        .contentType(JSON)
                        .content(json(Map.of(
                                "email", user.email(),
                                "password", "WrongPassword1!"
                        ))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unknownEmailIsRejected() throws Exception {

        mockMvc.perform(post("/api/auth/login")
                        .contentType(JSON)
                        .content(json(Map.of(
                                "email", uniqueEmail("missing"),
                                "password", PASSWORD
                        ))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void inactiveUserCannotLogin() throws Exception {

        String email = uniqueEmail("inactive");
        insertUser(email, PASSWORD, "CUSTOMER", false, true);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(JSON)
                        .content(json(Map.of(
                                "email", email,
                                "password", PASSWORD
                        ))))
                .andExpect(status().isForbidden());
    }

    @Test
    void meRequiresAuthentication() throws Exception {

        mockMvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void logoutRevokesToken() throws Exception {

        TestAccount user = createCustomerAccount();
        String token = login(user.email(), user.password());

        mockMvc.perform(post("/api/auth/logout")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk());

        flushAndClear();

        mockMvc.perform(get("/api/me")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isUnauthorized());
    }

    // ---------- helpers ----------


    private String registerCustomer() throws Exception {

        String email = uniqueEmail("reg");

        mockMvc.perform(post("/api/auth/register")
                        .contentType(JSON)
                        .content(json(customerPayload(email))))
                .andExpect(status().isCreated());

        return email;
    }

    private Map<String, Object> customerPayload(String email) {

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("firstName", "Ali");
        payload.put("lastName", "Rezaei");
        payload.put("email", email);
        payload.put("password", PASSWORD);
        payload.put("role", "CUSTOMER");
        payload.put("age", 30);
        return payload;
    }
}
