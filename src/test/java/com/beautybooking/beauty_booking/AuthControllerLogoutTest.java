
package com.beautybooking.beauty_booking;

import com.beautybooking.beauty_booking.controller.AuthController;
import com.beautybooking.beauty_booking.service.AuthService;
import com.beautybooking.beauty_booking.service.LoginService;
import com.beautybooking.beauty_booking.service.LogoutService;
import com.beautybooking.beauty_booking.service.PasswordResetService;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class AuthControllerLogoutTest {

    private final LogoutService logoutService = mock(LogoutService.class);

    private final AuthController controller = new AuthController(
            mock(AuthService.class),
            mock(LoginService.class),
            mock(PasswordResetService.class),
            logoutService
    );

    @Test
    void rejectsMissingHeader() {

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> controller.logout(null)
        );

        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatusCode());
    }

    @Test
    void rejectsNonBearerHeader() {

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> controller.logout("Basic abc")
        );

        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatusCode());
    }

    @Test
    void rejectsEmptyBearerToken() {

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> controller.logout("Bearer    ")
        );

        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatusCode());
    }

    @Test
    void acceptsValidBearerToken() {

        ResponseEntity<?> response =
                controller.logout("Bearer header.payload.signature");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(logoutService).logout("header.payload.signature");
    }
}
