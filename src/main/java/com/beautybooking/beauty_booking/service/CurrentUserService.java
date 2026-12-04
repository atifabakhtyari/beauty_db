package com.beautybooking.beauty_booking.service;

import com.beautybooking.beauty_booking.entity.Provider;
import com.beautybooking.beauty_booking.entity.User;
import com.beautybooking.beauty_booking.entity.UserRole;
import com.beautybooking.beauty_booking.exception.ResourceNotFoundException;
import com.beautybooking.beauty_booking.repository.ProviderRepository;
import com.beautybooking.beauty_booking.repository.UserRepository;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Small helper around the JWT-authenticated principal.
 * Role checks here are defense in depth on top of SecurityConfig and
 * @PreAuthorize; the URL rules remain the primary authorization layer.
 */
@Service
public class CurrentUserService {

    private final UserRepository userRepository;
    private final ProviderRepository providerRepository;

    public CurrentUserService(
            UserRepository userRepository,
            ProviderRepository providerRepository
    ) {
        this.userRepository = userRepository;
        this.providerRepository = providerRepository;
    }

    public User requireUser() {

        Authentication authentication = SecurityContextHolder
                .getContext()
                .getAuthentication();

        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication.getName() == null
                || "anonymousUser".equals(authentication.getName())) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "برای انجام این عملیات ابتدا وارد حساب شوید."
            );
        }

        return userRepository
                .findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "کاربر احراز هویت‌شده پیدا نشد."
                ));
    }

    public Long requireCustomerId() {

        User user = requireUser();

        if (user.getRole() != UserRole.CUSTOMER) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "این بخش فقط برای مشتریان است."
            );
        }

        return user.getUserId();
    }

    /**
     * Returns the provider profile of the authenticated provider.
     * Approved status is not required here: a pending provider may still
     * maintain the schedule that will be used after approval.
     */
    public Provider requireProviderProfile() {

        User user = requireUser();

        if (user.getRole() != UserRole.PROVIDER) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "این بخش فقط برای ارائه‌دهندگان است."
            );
        }

        Provider provider = providerRepository
                .findByUserId(user.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "ابتدا پروفایل ارائه‌دهنده را تکمیل کنید."
                ));

        if (!provider.isActive()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "حساب ارائه‌دهنده غیرفعال است."
            );
        }

        return provider;
    }
}
