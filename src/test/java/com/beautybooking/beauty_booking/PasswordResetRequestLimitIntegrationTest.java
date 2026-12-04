
package com.beautybooking.beauty_booking;

import com.beautybooking.beauty_booking.support.IntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.password-reset.resend-cooldown-seconds=0",
        "app.password-reset.max-requests-per-window=2"
})
@ActiveProfiles("test")
class PasswordResetRequestLimitIntegrationTest
        extends IntegrationTestSupport {

    @Test
    void thirdRequestInWindowIsRateLimited() throws Exception {

        TestAccount user = createCustomerAccount();

        request(user.email()).andExpect(status().isOk());
        request(user.email()).andExpect(status().isOk());

        request(user.email())
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.status").value(429));
    }

    private org.springframework.test.web.servlet.ResultActions request(
            String email
    ) throws Exception {
        return mockMvc.perform(
                post("/api/auth/password-reset/request")
                        .contentType(JSON)
                        .content(json(Map.of("email", email)))
        );
    }
}
