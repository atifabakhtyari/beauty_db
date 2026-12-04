
package com.beautybooking.beauty_booking;

import com.beautybooking.beauty_booking.service.PasswordResetRateLimiter;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PasswordResetRateLimiterTest {

    private static final String EMAIL = "user@example.com";

    @Test
    void firstRequestIsAllowed() {

        PasswordResetRateLimiter limiter =
                new PasswordResetRateLimiter(60, 5, 15, 10, 15);

        assertDoesNotThrow(() -> limiter.assertRequestAllowed(EMAIL));
    }

    @Test
    void secondRequestInsideCooldownIsRejected() {

        PasswordResetRateLimiter limiter =
                new PasswordResetRateLimiter(60, 5, 15, 10, 15);

        limiter.assertRequestAllowed(EMAIL);
        limiter.recordRequest(EMAIL);

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> limiter.assertRequestAllowed(EMAIL)
        );

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, ex.getStatusCode());
    }

    @Test
    void requestAfterZeroCooldownIsAllowed() {

        PasswordResetRateLimiter limiter =
                new PasswordResetRateLimiter(0, 5, 15, 10, 15);

        limiter.assertRequestAllowed(EMAIL);
        limiter.recordRequest(EMAIL);

        assertDoesNotThrow(() -> limiter.assertRequestAllowed(EMAIL));
    }

    @Test
    void requestWindowLimitIsEnforced() {

        PasswordResetRateLimiter limiter =
                new PasswordResetRateLimiter(0, 2, 15, 10, 15);

        limiter.assertRequestAllowed(EMAIL);
        limiter.recordRequest(EMAIL);
        limiter.assertRequestAllowed(EMAIL);
        limiter.recordRequest(EMAIL);

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> limiter.assertRequestAllowed(EMAIL)
        );

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, ex.getStatusCode());
    }

    @Test
    void verificationFailureLimitIsEnforced() {

        PasswordResetRateLimiter limiter =
                new PasswordResetRateLimiter(0, 5, 15, 2, 15);

        limiter.assertVerifyAllowed(EMAIL);
        limiter.recordVerifyFailure(EMAIL);
        limiter.recordVerifyFailure(EMAIL);

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> limiter.assertVerifyAllowed(EMAIL)
        );

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, ex.getStatusCode());
    }

    @Test
    void successfulVerificationClearsFailureHistory() {

        PasswordResetRateLimiter limiter =
                new PasswordResetRateLimiter(0, 5, 15, 1, 15);

        limiter.recordVerifyFailure(EMAIL);
        limiter.recordVerifySuccess(EMAIL);

        assertDoesNotThrow(() -> limiter.assertVerifyAllowed(EMAIL));
    }
}
