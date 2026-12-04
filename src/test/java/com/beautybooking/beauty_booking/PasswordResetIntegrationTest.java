
package com.beautybooking.beauty_booking;

import com.beautybooking.beauty_booking.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PasswordResetIntegrationTest extends IntegrationTestSupport {

    private static final String NEW_PASSWORD = "NewPassword456!";

    // ---------- request ----------

    @Test
    void requestForRegisteredEmailSendsCodeAndStoresOnlyHash()
            throws Exception {

        TestAccount user = createCustomerAccount();

        requestReset(user.email()).andExpect(status().isOk());

        String code = lastEmailedCode();

        Map<String, Object> row = jdbc.queryForMap(
                """
                SELECT code_hash, attempts, verified
                FROM public.password_reset_codes
                WHERE user_id = ?
                """,
                user.userId()
        );

        assertNotEquals(code, row.get("code_hash"));
        assertTrue(((String) row.get("code_hash")).startsWith("$2"));
        assertEquals(0, ((Number) row.get("attempts")).intValue());
        assertEquals(false, row.get("verified"));
    }

    @Test
    void unknownEmailGetsIdenticalResponseAndNoEmail() throws Exception {

        String knownEmail = createCustomerAccount().email();

        MvcResult known = requestReset(knownEmail)
                .andExpect(status().isOk())
                .andReturn();

        String unknownEmail = uniqueEmail("unknown");

        MvcResult unknown = requestReset(unknownEmail)
                .andExpect(status().isOk())
                .andReturn();

        assertEquals(content(known), content(unknown));

        long rows = count(
                "SELECT count(*) FROM public.password_reset_codes pr "
                        + "JOIN public.users u ON u.user_id = pr.user_id "
                        + "WHERE u.email = ?",
                unknownEmail
        );

        assertEquals(0, rows);
    }

    @Test
    void invalidEmailFormatIsRejected() throws Exception {

        mockMvc.perform(post("/api/auth/password-reset/request")
                        .contentType(JSON)
                        .content(json(Map.of("email", "not-an-email"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.validationErrors.email").exists());
    }

    @Test
    void missingEmailIsRejected() throws Exception {

        mockMvc.perform(post("/api/auth/password-reset/request")
                        .contentType(JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.email").exists());
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void emailDeliveryFailureReturns503AndRollsBackCode()
            throws Exception {

        // Run without the class-level test transaction so the service's own
        // transaction really commits or rolls back, as it does in production.
        TestAccount user = createCustomerAccount();

        try {
            doThrow(new MailSendException("smtp down"))
                    .when(mailSender).send(any(jakarta.mail.internet.MimeMessage.class));

            requestReset(user.email())
                    .andExpect(status().isServiceUnavailable());

            long rows = count(
                    "SELECT count(*) FROM public.password_reset_codes "
                            + "WHERE user_id = ?",
                    user.userId()
            );

            assertEquals(0, rows);
        } finally {
            jdbc.update(
                    "DELETE FROM public.password_reset_codes "
                            + "WHERE user_id = ?",
                    user.userId()
            );
            jdbc.update(
                    "DELETE FROM public.users WHERE user_id = ?",
                    user.userId()
            );
        }
    }

    // ---------- verify ----------

    @Test
    void correctCodeIsAccepted() throws Exception {

        TestAccount user = createCustomerAccount();
        requestReset(user.email());
        String code = lastEmailedCode();

        verify(user.email(), code).andExpect(status().isOk());
    }

    @Test
    void wrongCodeIsRejectedAndAttemptsIncrement() throws Exception {

        TestAccount user = createCustomerAccount();
        requestReset(user.email());
        String code = lastEmailedCode();
        String wrong = code.equals("000000") ? "111111" : "000000";

        verify(user.email(), wrong).andExpect(status().isBadRequest());

        Integer attempts = jdbc.queryForObject(
                "SELECT attempts FROM public.password_reset_codes "
                        + "WHERE user_id = ?",
                Integer.class,
                user.userId()
        );

        assertEquals(1, attempts);
    }

    @Test
    void expiredCodeIsRejected() throws Exception {

        TestAccount user = createCustomerAccount();
        requestReset(user.email());
        String code = lastEmailedCode();

        jdbc.update(
                """
                UPDATE public.password_reset_codes
                SET expires_at = CURRENT_TIMESTAMP - INTERVAL '1 minute'
                WHERE user_id = ?
                """,
                user.userId()
        );

        verify(user.email(), code).andExpect(status().isBadRequest());
    }

    @Test
    void codeForAnotherEmailIsRejected() throws Exception {

        TestAccount first = createCustomerAccount();
        TestAccount second = createCustomerAccount();

        requestReset(first.email());
        String code = lastEmailedCode();

        verify(second.email(), code).andExpect(status().isBadRequest());
    }

    @Test
    void malformedCodesAreRejected() throws Exception {

        TestAccount user = createCustomerAccount();
        requestReset(user.email());

        verify(user.email(), "12345").andExpect(status().isBadRequest());
        verify(user.email(), "1234567").andExpect(status().isBadRequest());
        verify(user.email(), "abcdef").andExpect(status().isBadRequest());
    }

    @Test
    void missingCodeIsRejected() throws Exception {

        mockMvc.perform(post("/api/auth/password-reset/verify")
                        .contentType(JSON)
                        .content(json(Map.of("email", "a@example.com"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.code").exists());
    }

    @Test
    void codeCannotBeVerifiedAfterMaximumAttempts() throws Exception {

        TestAccount user = createCustomerAccount();
        requestReset(user.email());
        String code = lastEmailedCode();

        jdbc.update(
                "UPDATE public.password_reset_codes SET attempts = 5 "
                        + "WHERE user_id = ?",
                user.userId()
        );

        verify(user.email(), code).andExpect(status().isBadRequest());
    }

    @Test
    void verifiedCodeCannotBeReused() throws Exception {

        TestAccount user = createCustomerAccount();
        requestReset(user.email());
        String code = lastEmailedCode();

        verify(user.email(), code).andExpect(status().isOk());
        verify(user.email(), code).andExpect(status().isBadRequest());
    }

    // ---------- confirm ----------

    @Test
    void confirmWithoutVerificationIsRejected() throws Exception {

        TestAccount user = createCustomerAccount();
        requestReset(user.email());

        confirm(user.email(), NEW_PASSWORD)
                .andExpect(status().isBadRequest());
    }

    @Test
    void weakPasswordIsRejected() throws Exception {

        TestAccount user = createCustomerAccount();
        requestReset(user.email());
        verify(user.email(), lastEmailedCode())
                .andExpect(status().isOk());

        confirm(user.email(), "short").andExpect(status().isBadRequest());
    }

    @Test
    void missingPasswordIsRejected() throws Exception {

        mockMvc.perform(post("/api/auth/password-reset/confirm")
                        .contentType(JSON)
                        .content(json(Map.of("email", "a@example.com"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.newPassword").exists());
    }

    @Test
    void fullResetChangesPasswordAndInvalidatesOldToken()
            throws Exception {

        TestAccount user = createCustomerAccount();

        String oldToken = login(user.email(), user.password());

        // JWT timestamps have second precision; make sure the reset happens
        // in a later second than token issuance.
        Thread.sleep(1100);

        requestReset(user.email());
        verify(user.email(), lastEmailedCode())
                .andExpect(status().isOk());
        confirm(user.email(), NEW_PASSWORD)
                .andExpect(status().isOk());

        // The whole test shares one persistence context across MockMvc calls.
        // Clear it so the following requests see the JDBC password update the
        // way separate production requests would.
        flushAndClear();

        // Old password no longer works.
        mockMvc.perform(post("/api/auth/login")
                        .contentType(JSON)
                        .content(json(Map.of(
                                "email", user.email(),
                                "password", user.password()
                        ))))
                .andExpect(status().isUnauthorized());

        // New password works.
        String newToken = login(user.email(), NEW_PASSWORD);

        // Token issued before the reset is rejected.
        mockMvc.perform(get("/api/me")
                        .header("Authorization", bearer(oldToken)))
                .andExpect(status().isUnauthorized());

        // Token issued after the reset is accepted.
        mockMvc.perform(get("/api/me")
                        .header("Authorization", bearer(newToken)))
                .andExpect(status().isOk());

        assertEquals(0, count(
                "SELECT count(*) FROM public.password_reset_codes "
                        + "WHERE user_id = ?",
                user.userId()
        ));
    }

    @Test
    void repeatedRequestsKeepSingleResetRow() throws Exception {

        TestAccount user = createCustomerAccount();

        requestReset(user.email()).andExpect(status().isOk());
        requestReset(user.email()).andExpect(status().isOk());

        assertEquals(1, count(
                "SELECT count(*) FROM public.password_reset_codes "
                        + "WHERE user_id = ?",
                user.userId()
        ));
    }

    // ---------- helpers ----------

    private org.springframework.test.web.servlet.ResultActions requestReset(
            String email
    ) throws Exception {
        return mockMvc.perform(
                post("/api/auth/password-reset/request")
                        .contentType(JSON)
                        .content(json(Map.of("email", email)))
        );
    }

    private org.springframework.test.web.servlet.ResultActions verify(
            String email,
            String code
    ) throws Exception {
        return mockMvc.perform(
                post("/api/auth/password-reset/verify")
                        .contentType(JSON)
                        .content(json(Map.of(
                                "email", email,
                                "code", code
                        )))
        );
    }

    private org.springframework.test.web.servlet.ResultActions confirm(
            String email,
            String newPassword
    ) throws Exception {
        return mockMvc.perform(
                post("/api/auth/password-reset/confirm")
                        .contentType(JSON)
                        .content(json(Map.of(
                                "email", email,
                                "newPassword", newPassword
                        )))
        );
    }
}
