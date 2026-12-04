
package com.beautybooking.beauty_booking.service;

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

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ServicePortfolioService {

    private static final int MAX_DESCRIPTION_LENGTH = 1000;

    private final ServicePortfolioItemRepository portfolioRepository;
    private final ProviderServiceRepository serviceRepository;
    private final ProviderRepository providerRepository;
    private final UserRepository userRepository;
    private final ProviderImageStorageService storage;

    public ServicePortfolioService(
            ServicePortfolioItemRepository portfolioRepository,
            ProviderServiceRepository serviceRepository,
            ProviderRepository providerRepository,
            UserRepository userRepository,
            ProviderImageStorageService storage
    ) {
        this.portfolioRepository = portfolioRepository;
        this.serviceRepository = serviceRepository;
        this.providerRepository = providerRepository;
        this.userRepository = userRepository;
        this.storage = storage;
    }

    @Transactional
    public ServicePortfolioImageResponse uploadServiceImage(
            Long serviceId,
            MultipartFile file,
            String description
    ) {

        if (serviceId == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "شناسه خدمت الزامی است."
            );
        }

        Provider provider = getCurrentProvider();

        // مالکیت خدمت از سمت سرور بررسی می‌شود؛ هیچ شناسه‌ای از کلاینت پذیرفته نمی‌شود.
        ProviderService service = serviceRepository
                .findByServiceIdAndProviderId(
                        serviceId,
                        provider.getProviderId()
                )
                .orElseThrow(() -> new ResourceNotFoundException(
                        "خدمت موردنظر پیدا نشد یا متعلق به شما نیست."
                ));

        // توضیح را قبل از ذخیره فایل اعتبارسنجی می‌کنیم تا در صورت خطا
        // فایل بدون رکورد در دیتابیس باقی نماند.
        String normalizedDescription = normalizeDescription(description);

        String imageUrl = storage.save(file);

        ServicePortfolioItem item = new ServicePortfolioItem();
        item.setServiceId(service.getServiceId());
        item.setImageUrl(imageUrl);
        item.setDescription(normalizedDescription);

        try {
            ServicePortfolioItem saved =
                    portfolioRepository.saveAndFlush(item);
            return toResponse(saved);
        } catch (RuntimeException e) {
            // اگر ذخیره در دیتابیس شکست بخورد، فایل ذخیره‌شده حذف می‌شود.
            storage.delete(imageUrl);
            throw e;
        }
    }

    private Provider getCurrentProvider() {

        Authentication authentication = SecurityContextHolder
                .getContext()
                .getAuthentication();

        if (authentication == null ||
                !authentication.isAuthenticated() ||
                authentication.getName() == null ||
                authentication.getName().equals("anonymousUser")) {

            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "ابتدا وارد حساب کاربری شوید."
            );
        }

        User user = userRepository
                .findByEmailIgnoreCase(authentication.getName())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "کاربر پیدا نشد."
                ));

        if (user.getRole() != UserRole.PROVIDER) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "فقط ارائه‌دهنده خدمات می‌تواند تصاویر خدمت را مدیریت کند."
            );
        }

        return providerRepository.findByUserId(user.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "ابتدا پروفایل ارائه‌دهنده را ایجاد کنید."
                ));
    }

    private String normalizeDescription(String description) {

        if (description == null) {
            return null;
        }

        String trimmed = description.trim();

        if (trimmed.isEmpty()) {
            return null;
        }

        if (trimmed.length() > MAX_DESCRIPTION_LENGTH) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "توضیح تصویر نباید بیشتر از ۱۰۰۰ کاراکتر باشد."
            );
        }

        return trimmed;
    }

    private ServicePortfolioImageResponse toResponse(
            ServicePortfolioItem item
    ) {
        return new ServicePortfolioImageResponse(
                item.getPortfolioId(),
                item.getServiceId(),
                item.getImageUrl(),
                item.getDescription(),
                item.getCreatedAt()
        );
    }
}
