
package com.beautybooking.beauty_booking;

import com.beautybooking.beauty_booking.dto.CreateServiceRequest;
import com.beautybooking.beauty_booking.dto.ServiceResponse;
import com.beautybooking.beauty_booking.dto.UpdateServiceRequest;
import com.beautybooking.beauty_booking.entity.Provider;
import com.beautybooking.beauty_booking.entity.ProviderApprovalStatus;
import com.beautybooking.beauty_booking.entity.ProviderService;
import com.beautybooking.beauty_booking.entity.ServiceCategory;
import com.beautybooking.beauty_booking.entity.User;
import com.beautybooking.beauty_booking.entity.UserRole;
import com.beautybooking.beauty_booking.repository.ProviderRepository;
import com.beautybooking.beauty_booking.repository.ProviderServiceRepository;
import com.beautybooking.beauty_booking.repository.ServiceCategoryRepository;
import com.beautybooking.beauty_booking.repository.ServicePortfolioItemRepository;
import com.beautybooking.beauty_booking.repository.UserRepository;
import com.beautybooking.beauty_booking.service.ProviderImageStorageService;
import com.beautybooking.beauty_booking.service.ServiceManagementService;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ServiceManagementServiceTest {

    private static final String EMAIL = "provider@example.com";
    private static final long USER_ID = 61L;
    private static final long PROVIDER_ID = 8L;
    private static final long SERVICE_ID = 2L;

    private final UserRepository userRepository =
            mock(UserRepository.class);
    private final ProviderRepository providerRepository =
            mock(ProviderRepository.class);
    private final ProviderServiceRepository serviceRepository =
            mock(ProviderServiceRepository.class);
    private final ServiceCategoryRepository categoryRepository =
            mock(ServiceCategoryRepository.class);
    private final ServicePortfolioItemRepository portfolioRepository =
            mock(ServicePortfolioItemRepository.class);
    private final ProviderImageStorageService storage =
            mock(ProviderImageStorageService.class);

    private final ServiceManagementService service =
            new ServiceManagementService(
                    userRepository,
                    providerRepository,
                    serviceRepository,
                    categoryRepository,
                    portfolioRepository,
                    storage
            );

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void getServiceReturnsPersistedActiveStatus() {

        authenticate();
        prepareProvider(ProviderApprovalStatus.APPROVED);

        ProviderService entity = serviceEntity(false);
        when(serviceRepository.findByServiceIdAndProviderId(
                SERVICE_ID, PROVIDER_ID))
                .thenReturn(Optional.of(entity));

        ServiceResponse response = service.getService(SERVICE_ID);

        assertEquals(SERVICE_ID, response.serviceId());
        assertFalse(response.isActive());
        assertEquals("مو", response.categoryName());
    }

    @Test
    void pendingProviderCreatesDraftService() {

        authenticate();
        prepareProvider(ProviderApprovalStatus.PENDING);
        prepareCreate();

        ServiceResponse response = service.createService(
                new CreateServiceRequest(
                        "کوتاهی",
                        new BigDecimal("150000"),
                        30,
                        "hair"
                )
        );

        assertFalse(response.isActive());

        ArgumentCaptor<ProviderService> captor =
                ArgumentCaptor.forClass(ProviderService.class);
        verify(serviceRepository).saveAndFlush(captor.capture());
        assertFalse(captor.getValue().isActive());
    }

    @Test
    void approvedProviderCreatesPublishedService() {

        authenticate();
        prepareProvider(ProviderApprovalStatus.APPROVED);
        prepareCreate();

        ServiceResponse response = service.createService(
                new CreateServiceRequest(
                        "کوتاهی",
                        new BigDecimal("150000"),
                        30,
                        "hair"
                )
        );

        assertTrue(response.isActive());
    }

    @Test
    void pendingProviderCannotPublishDraft() {

        authenticate();
        prepareProvider(ProviderApprovalStatus.PENDING);

        when(serviceRepository.findByServiceIdAndProviderId(
                SERVICE_ID, PROVIDER_ID))
                .thenReturn(Optional.of(serviceEntity(false)));

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.updateService(
                        SERVICE_ID,
                        new UpdateServiceRequest(
                                null, null, null, null, true
                        )
                )
        );

        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
    }

    @Test
    void approvedProviderPublishesDraft() {

        authenticate();
        prepareProvider(ProviderApprovalStatus.APPROVED);

        ProviderService entity = serviceEntity(false);
        when(serviceRepository.findByServiceIdAndProviderId(
                SERVICE_ID, PROVIDER_ID))
                .thenReturn(Optional.of(entity));
        when(serviceRepository.saveAndFlush(any(ProviderService.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ServiceResponse response = service.updateService(
                SERVICE_ID,
                new UpdateServiceRequest(
                        null, null, null, null, true
                )
        );

        assertTrue(response.isActive());
        assertTrue(entity.isActive());
    }

    @Test
    void approvedProviderCanUnpublishService() {

        authenticate();
        prepareProvider(ProviderApprovalStatus.APPROVED);

        ProviderService entity = serviceEntity(true);
        when(serviceRepository.findByServiceIdAndProviderId(
                SERVICE_ID, PROVIDER_ID))
                .thenReturn(Optional.of(entity));
        when(serviceRepository.saveAndFlush(any(ProviderService.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ServiceResponse response = service.updateService(
                SERVICE_ID,
                new UpdateServiceRequest(
                        null, null, null, null, false
                )
        );

        assertFalse(response.isActive());
    }

    @Test
    void emptyPatchIsRejected() {

        authenticate();
        prepareProvider(ProviderApprovalStatus.APPROVED);

        when(serviceRepository.findByServiceIdAndProviderId(
                SERVICE_ID, PROVIDER_ID))
                .thenReturn(Optional.of(serviceEntity(false)));

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.updateService(
                        SERVICE_ID,
                        new UpdateServiceRequest(
                                null, null, null, null, null
                        )
                )
        );

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    @Test
    void fractionalPriceIsRejected() {

        authenticate();
        prepareProvider(ProviderApprovalStatus.APPROVED);
        when(categoryRepository.findById("hair"))
                .thenReturn(Optional.of(new ServiceCategory("hair", "مو")));

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> service.createService(
                        new CreateServiceRequest(
                                "کوتاهی",
                                new BigDecimal("150000.50"),
                                30,
                                "hair"
                        )
                )
        );

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    private void prepareProvider(ProviderApprovalStatus status) {
        when(userRepository.findByEmailIgnoreCase(EMAIL))
                .thenReturn(Optional.of(user()));
        when(providerRepository.findByUserId(USER_ID))
                .thenReturn(Optional.of(provider(status)));
    }

    private void prepareCreate() {
        when(categoryRepository.findById("hair"))
                .thenReturn(Optional.of(new ServiceCategory("hair", "مو")));
        when(serviceRepository
                .existsByProviderIdAndServiceNameIgnoreCase(
                        PROVIDER_ID, "کوتاهی"))
                .thenReturn(false);
        when(serviceRepository.saveAndFlush(any(ProviderService.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private void authenticate() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        EMAIL,
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_PROVIDER"))
                )
        );
    }

    private User user() {
        User user = new User();
        ReflectionTestUtils.setField(user, "userId", USER_ID);
        user.setEmail(EMAIL);
        user.setRole(UserRole.PROVIDER);
        user.setActive(true);
        return user;
    }

    private Provider provider(ProviderApprovalStatus status) {
        Provider provider = new Provider();
        ReflectionTestUtils.setField(provider, "providerId", PROVIDER_ID);
        provider.setUserId(USER_ID);
        provider.setApprovalStatus(status);
        provider.setActive(true);
        return provider;
    }

    private ProviderService serviceEntity(boolean active) {
        ProviderService entity = new ProviderService();
        ReflectionTestUtils.setField(entity, "serviceId", SERVICE_ID);
        entity.setProviderId(PROVIDER_ID);
        entity.setServiceName("مو");
        entity.setPrice(new BigDecimal("150000"));
        entity.setDurationMinutes(60);
        entity.setCategory(new ServiceCategory("hair", "مو"));
        entity.setActive(active);
        return entity;
    }
}
