
package com.beautybooking.beauty_booking;

import com.beautybooking.beauty_booking.dto.ServicePortfolioImageResponse;
import com.beautybooking.beauty_booking.entity.Provider;
import com.beautybooking.beauty_booking.entity.ProviderService;
import com.beautybooking.beauty_booking.entity.ServicePortfolioItem;
import com.beautybooking.beauty_booking.entity.User;
import com.beautybooking.beauty_booking.entity.UserRole;
import com.beautybooking.beauty_booking.exception.ResourceNotFoundException;
import com.beautybooking.beauty_booking.repository.ProviderRepository;
import com.beautybooking.beauty_booking.repository.ProviderServiceRepository;
import com.beautybooking.beauty_booking.repository.ServicePortfolioItemRepository;
import com.beautybooking.beauty_booking.repository.UserRepository;
import com.beautybooking.beauty_booking.service.ProviderImageStorageService;
import com.beautybooking.beauty_booking.service.ServicePortfolioService;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ServicePortfolioServiceTest {

    private static final String EMAIL = "provider@example.com";
    private static final long USER_ID = 61L;
    private static final long PROVIDER_ID = 8L;
    private static final long SERVICE_ID = 2L;
    private static final String IMAGE_URL =
            "/api/public/provider-images/abc.jpg";

    private final ServicePortfolioItemRepository portfolioRepository =
            mock(ServicePortfolioItemRepository.class);
    private final ProviderServiceRepository serviceRepository =
            mock(ProviderServiceRepository.class);
    private final ProviderRepository providerRepository =
            mock(ProviderRepository.class);
    private final UserRepository userRepository =
            mock(UserRepository.class);
    private final ProviderImageStorageService storage =
            mock(ProviderImageStorageService.class);

    private final ServicePortfolioService service =
            new ServicePortfolioService(
                    portfolioRepository,
                    serviceRepository,
                    providerRepository,
                    userRepository,
                    storage
            );

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void uploadsImageForOwnedService() {

        authenticate(UserRole.PROVIDER);
        MultipartFile file = mock(MultipartFile.class);

        when(userRepository.findByEmailIgnoreCase(EMAIL))
                .thenReturn(Optional.of(user(UserRole.PROVIDER)));
        when(providerRepository.findByUserId(USER_ID))
                .thenReturn(Optional.of(provider()));
        when(serviceRepository.findByServiceIdAndProviderId(
                SERVICE_ID, PROVIDER_ID))
                .thenReturn(Optional.of(serviceEntity()));
        when(storage.save(file)).thenReturn(IMAGE_URL);
        when(portfolioRepository.saveAndFlush(any(ServicePortfolioItem.class)))
                .thenAnswer(invocation -> {
                    ServicePortfolioItem item = invocation.getArgument(0);
                    ReflectionTestUtils.setField(item, "portfolioId", 5L);
                    return item;
                });

        ServicePortfolioImageResponse response =
                service.uploadServiceImage(
                        SERVICE_ID,
                        file,
                        "  نمونه کار  "
                );

        assertEquals(5L, response.portfolioId());
        assertEquals(SERVICE_ID, response.serviceId());
        assertEquals(IMAGE_URL, response.imageUrl());
        assertEquals("نمونه کار", response.description());
        verify(storage).save(file);
    }

    @Test
    void rejectsServiceNotOwnedByProvider() {

        authenticate(UserRole.PROVIDER);
        MultipartFile file = mock(MultipartFile.class);

        when(userRepository.findByEmailIgnoreCase(EMAIL))
                .thenReturn(Optional.of(user(UserRole.PROVIDER)));
        when(providerRepository.findByUserId(USER_ID))
                .thenReturn(Optional.of(provider()));
        when(serviceRepository.findByServiceIdAndProviderId(
                999L, PROVIDER_ID))
                .thenReturn(Optional.empty());

        assertThrows(
                ResourceNotFoundException.class,
                () -> service.uploadServiceImage(999L, file, null)
        );

        verify(storage, never()).save(any());
    }

    @Test
    void deletesStoredFileWhenDatabaseSaveFails() {

        authenticate(UserRole.PROVIDER);
        MultipartFile file = mock(MultipartFile.class);

        when(userRepository.findByEmailIgnoreCase(EMAIL))
                .thenReturn(Optional.of(user(UserRole.PROVIDER)));
        when(providerRepository.findByUserId(USER_ID))
                .thenReturn(Optional.of(provider()));
        when(serviceRepository.findByServiceIdAndProviderId(
                SERVICE_ID, PROVIDER_ID))
                .thenReturn(Optional.of(serviceEntity()));
        when(storage.save(file)).thenReturn(IMAGE_URL);
        when(portfolioRepository.saveAndFlush(any(ServicePortfolioItem.class)))
                .thenThrow(new RuntimeException("database error"));

        assertThrows(
                RuntimeException.class,
                () -> service.uploadServiceImage(SERVICE_ID, file, null)
        );

        verify(storage).delete(IMAGE_URL);
    }

    @Test
    void rejectsNonProviderRole() {

        authenticate(UserRole.CUSTOMER);
        MultipartFile file = mock(MultipartFile.class);

        when(userRepository.findByEmailIgnoreCase(EMAIL))
                .thenReturn(Optional.of(user(UserRole.CUSTOMER)));

        assertThrows(
                ResponseStatusException.class,
                () -> service.uploadServiceImage(SERVICE_ID, file, null)
        );
    }

    private void authenticate(UserRole role) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        EMAIL,
                        null,
                        List.of(new SimpleGrantedAuthority(
                                "ROLE_" + role.name()))
                )
        );
    }

    private User user(UserRole role) {
        User user = new User();
        ReflectionTestUtils.setField(user, "userId", USER_ID);
        user.setEmail(EMAIL);
        user.setRole(role);
        user.setActive(true);
        return user;
    }

    private Provider provider() {
        Provider provider = new Provider();
        ReflectionTestUtils.setField(provider, "providerId", PROVIDER_ID);
        provider.setUserId(USER_ID);
        provider.setActive(true);
        return provider;
    }

    private ProviderService serviceEntity() {
        ProviderService entity = new ProviderService();
        ReflectionTestUtils.setField(entity, "serviceId", SERVICE_ID);
        entity.setProviderId(PROVIDER_ID);
        entity.setServiceName("مو");
        return entity;
    }
}
