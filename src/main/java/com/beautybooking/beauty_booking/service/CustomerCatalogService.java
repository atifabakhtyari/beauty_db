package com.beautybooking.beauty_booking.service;

import com.beautybooking.beauty_booking.dto.CustomerServiceDetailResponse;
import com.beautybooking.beauty_booking.dto.CustomerServiceSummaryResponse;
import com.beautybooking.beauty_booking.dto.PageResponse;
import com.beautybooking.beauty_booking.dto.ProviderImageResponse;
import com.beautybooking.beauty_booking.dto.ProviderSummaryResponse;
import com.beautybooking.beauty_booking.dto.ServicePortfolioImageResponse;
import com.beautybooking.beauty_booking.entity.Provider;
import com.beautybooking.beauty_booking.entity.ProviderApprovalStatus;
import com.beautybooking.beauty_booking.entity.ProviderService;
import com.beautybooking.beauty_booking.entity.ProviderType;
import com.beautybooking.beauty_booking.entity.User;
import com.beautybooking.beauty_booking.exception.BusinessException;
import com.beautybooking.beauty_booking.exception.ResourceNotFoundException;
import com.beautybooking.beauty_booking.repository.ProviderImageRepository;
import com.beautybooking.beauty_booking.repository.ProviderRepository;
import com.beautybooking.beauty_booking.repository.ProviderServiceRepository;
import com.beautybooking.beauty_booking.repository.ServicePortfolioItemRepository;
import com.beautybooking.beauty_booking.repository.UserRepository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class CustomerCatalogService {

    private static final int MAX_PAGE_SIZE = 50;
    private static final int DEFAULT_PAGE_SIZE = 20;

    private final NamedParameterJdbcTemplate namedJdbc;
    private final JdbcTemplate jdbc;
    private final ProviderServiceRepository serviceRepository;
    private final ProviderRepository providerRepository;
    private final UserRepository userRepository;
    private final ServicePortfolioItemRepository portfolioRepository;
    private final ProviderImageRepository imageRepository;

    public CustomerCatalogService(
            JdbcTemplate jdbc,
            ProviderServiceRepository serviceRepository,
            ProviderRepository providerRepository,
            UserRepository userRepository,
            ServicePortfolioItemRepository portfolioRepository,
            ProviderImageRepository imageRepository
    ) {
        this.jdbc = jdbc;
        this.namedJdbc = new NamedParameterJdbcTemplate(jdbc);
        this.serviceRepository = serviceRepository;
        this.providerRepository = providerRepository;
        this.userRepository = userRepository;
        this.portfolioRepository = portfolioRepository;
        this.imageRepository = imageRepository;
    }

    // ------------------------------------------------------------------
    // Search
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public PageResponse<CustomerServiceSummaryResponse> search(
            Integer page,
            Integer size,
            String keyword,
            String providerName,
            String categoryId,
            Long audienceId,
            Long provinceId,
            Long cityId,
            Long minPrice,
            Long maxPrice,
            String sort
    ) {

        int resolvedPage = page == null ? 0 : page;
        int resolvedSize = size == null ? DEFAULT_PAGE_SIZE : size;
        String resolvedSort = sort == null || sort.isBlank()
                ? "newest"
                : sort.trim().toLowerCase(Locale.ROOT);

        validateSearchParameters(
                resolvedPage,
                resolvedSize,
                keyword,
                providerName,
                minPrice,
                maxPrice,
                resolvedSort
        );

        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("keyword", likePattern(keyword))
                .addValue("providerName", likePattern(providerName))
                .addValue("categoryId", blankToNull(categoryId))
                .addValue("audienceId", audienceId)
                .addValue("provinceId", provinceId)
                .addValue("cityId", cityId)
                .addValue("minPrice", minPrice)
                .addValue("maxPrice", maxPrice)
                .addValue("limit", resolvedSize)
                .addValue("offset", resolvedPage * resolvedSize);

        String where = """
                WHERE s.is_active = TRUE
                  AND p.is_active = TRUE
                  AND p.approval_status = 'APPROVED'
                  AND u.is_active = TRUE
                  AND (CAST(:keyword AS text) IS NULL
                       OR lower(s.service_name) LIKE CAST(:keyword AS text))
                  AND (CAST(:providerName AS text) IS NULL
                       OR lower(p.provider_name) LIKE CAST(:providerName AS text))
                  AND (CAST(:categoryId AS varchar) IS NULL
                       OR s.category_id = CAST(:categoryId AS varchar))
                  AND (CAST(:audienceId AS bigint) IS NULL
                       OR s.audience_id = CAST(:audienceId AS bigint)
                       OR s.audience_id IS NULL)
                  AND (CAST(:minPrice AS bigint) IS NULL
                       OR s.price >= CAST(:minPrice AS bigint))
                  AND (CAST(:maxPrice AS bigint) IS NULL
                       OR s.price <= CAST(:maxPrice AS bigint))
                  AND (CAST(:provinceId AS bigint) IS NULL
                       OR EXISTS (
                           SELECT 1
                           FROM public.cities c
                           WHERE c.province_id = CAST(:provinceId AS bigint)
                             AND (
                                 c.city_id = p.city_id
                                 OR lower(btrim(c.name)) = lower(btrim(p.city))
                             )
                       ))
                  AND (CAST(:cityId AS bigint) IS NULL
                       OR p.city_id = CAST(:cityId AS bigint)
                       OR lower(btrim(p.city)) = (
                           SELECT lower(btrim(c2.name))
                           FROM public.cities c2
                           WHERE c2.city_id = CAST(:cityId AS bigint)
                       ))
                """;

        String from = """
                FROM public.services s
                JOIN public.providers p ON p.provider_id = s.provider_id
                JOIN public.users u
                  ON u.user_id = p.user_id
                 AND u.is_active = TRUE
                LEFT JOIN public.service_categories sc ON sc.id = s.category_id
                LEFT JOIN public.service_audiences sa
                  ON sa.audience_id = s.audience_id
                """;

        String select = """
                SELECT s.service_id,
                       s.service_name,
                       s.price,
                       s.duration_minutes,
                       s.category_id,
                       sc.name AS category_name,
                       s.audience_id,
                       sa.name AS audience_name,
                       p.provider_id,
                       p.provider_name,
                       p.provider_type::text AS provider_type,
                       p.city,
                       p.neighborhood,
                       p.cover_image_url,
                       COALESCE((
                           SELECT ROUND(AVG(r.rating)::numeric, 1)
                           FROM public.reviews r
                           WHERE r.provider_id = p.provider_id
                       ), 0) AS average_rating
                """;

        String sql = select + from + where
                + " ORDER BY " + orderBy(resolvedSort)
                + " LIMIT :limit OFFSET :offset";

        List<CustomerServiceSummaryResponse> items =
                namedJdbc.query(sql, params, this::mapSummary);

        Long total = namedJdbc.queryForObject(
                "SELECT count(*) " + from + where,
                params,
                Long.class
        );

        long totalItems = total == null ? 0 : total;
        int totalPages = resolvedSize == 0
                ? 0
                : (int) Math.ceil((double) totalItems / resolvedSize);

        return new PageResponse<>(
                items,
                resolvedPage,
                resolvedSize,
                totalItems,
                totalPages
        );
    }

    private void validateSearchParameters(
            int page,
            int size,
            String keyword,
            String providerName,
            Long minPrice,
            Long maxPrice,
            String sort
    ) {
        if (page < 0) {
            throw new BusinessException("شماره صفحه نمی‌تواند منفی باشد.");
        }

        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new BusinessException(
                    "تعداد آیتم‌های هر صفحه باید بین 1 و 50 باشد."
            );
        }

        if (keyword != null && keyword.trim().length() > 100) {
            throw new BusinessException(
                    "عبارت جست‌وجو نباید بیشتر از 100 کاراکتر باشد."
            );
        }

        if (providerName != null && providerName.trim().length() > 150) {
            throw new BusinessException(
                    "نام ارائه‌دهنده نباید بیشتر از 150 کاراکتر باشد."
            );
        }

        if (minPrice != null && minPrice < 0) {
            throw new BusinessException("حداقل قیمت نمی‌تواند منفی باشد.");
        }

        if (maxPrice != null && maxPrice < 0) {
            throw new BusinessException("حداکثر قیمت نمی‌تواند منفی باشد.");
        }

        if (minPrice != null && maxPrice != null && minPrice > maxPrice) {
            throw new BusinessException(
                    "حداقل قیمت نمی‌تواند بیشتر از حداکثر قیمت باشد."
            );
        }

        if (!List.of("newest", "price_asc", "price_desc", "rating_desc")
                .contains(sort)) {
            throw new BusinessException(
                    "ترتیب مرتب‌سازی نامعتبر است. مقادیر مجاز: "
                            + "newest, price_asc, price_desc, rating_desc"
            );
        }
    }

    private String orderBy(String sort) {
        return switch (sort) {
            case "price_asc" -> "s.price ASC, s.service_id ASC";
            case "price_desc" -> "s.price DESC, s.service_id ASC";
            case "rating_desc" -> "average_rating DESC, s.service_id ASC";
            default -> "s.created_at DESC, s.service_id DESC";
        };
    }

    private String likePattern(String value) {
        String normalized = blankToNull(value);
        if (normalized == null) {
            return null;
        }
        return "%" + normalized.toLowerCase(Locale.ROOT) + "%";
    }

    private String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private CustomerServiceSummaryResponse mapSummary(
            ResultSet rs,
            int rowNumber
    ) throws SQLException {

        long audienceId = rs.getLong("audience_id");
        Long resolvedAudienceId = rs.wasNull() ? null : audienceId;

        return new CustomerServiceSummaryResponse(
                rs.getLong("service_id"),
                rs.getString("service_name"),
                rs.getBigDecimal("price"),
                rs.getInt("duration_minutes"),
                rs.getString("category_id"),
                rs.getString("category_name"),
                resolvedAudienceId,
                rs.getString("audience_name"),
                rs.getLong("provider_id"),
                rs.getString("provider_name"),
                ProviderType.valueOf(rs.getString("provider_type")),
                rs.getString("city"),
                rs.getString("neighborhood"),
                rs.getString("cover_image_url"),
                rs.getBigDecimal("average_rating")
        );
    }

    // ------------------------------------------------------------------
    // Detail
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public CustomerServiceDetailResponse getServiceDetail(Long serviceId) {

        ProviderService service = serviceRepository
                .findByServiceId(serviceId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "خدمت موردنظر پیدا نشد یا در دسترس نیست."
                ));

        if (!service.isActive()) {
            throw new ResourceNotFoundException(
                    "خدمت موردنظر پیدا نشد یا در دسترس نیست."
            );
        }

        Provider provider = providerRepository
                .findById(service.getProviderId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "خدمت موردنظر پیدا نشد یا در دسترس نیست."
                ));

        if (!provider.isActive()
                || provider.getApprovalStatus()
                != ProviderApprovalStatus.APPROVED) {
            throw new ResourceNotFoundException(
                    "خدمت موردنظر پیدا نشد یا در دسترس نیست."
            );
        }

        User owner = userRepository.findById(provider.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "خدمت موردنظر پیدا نشد یا در دسترس نیست."
                ));

        if (!owner.isActive()) {
            throw new ResourceNotFoundException(
                    "خدمت موردنظر پیدا نشد یا در دسترس نیست."
            );
        }

        BigDecimal averageRating = jdbc.queryForObject(
                """
                SELECT COALESCE(ROUND(AVG(rating)::numeric, 1), 0)
                FROM public.reviews
                WHERE provider_id = ?
                """,
                BigDecimal.class,
                provider.getProviderId()
        );

        ProviderSummaryResponse providerSummary =
                new ProviderSummaryResponse(
                        provider.getProviderId(),
                        provider.getProviderName(),
                        provider.getProviderType(),
                        provider.getCity(),
                        provider.getNeighborhood(),
                        provider.getAddress(),
                        provider.getContactPhone(),
                        provider.getIntroduction(),
                        provider.getInstagramUrl(),
                        provider.getCoverImageUrl(),
                        averageRating
                );

        List<ServicePortfolioImageResponse> portfolioImages =
                portfolioRepository
                        .findByServiceIdOrderByCreatedAtDesc(serviceId)
                        .stream()
                        .map(item -> new ServicePortfolioImageResponse(
                                item.getPortfolioId(),
                                item.getServiceId(),
                                item.getImageUrl(),
                                item.getDescription(),
                                item.getCreatedAt()
                        ))
                        .toList();

        List<ProviderImageResponse> galleryImages =
                imageRepository
                        .findByProviderIdOrderByDisplayOrderAscCreatedAtDesc(
                                provider.getProviderId()
                        )
                        .stream()
                        .map(image -> new ProviderImageResponse(
                                image.getImageId(),
                                image.getImageUrl(),
                                image.getImageType(),
                                image.getDisplayOrder(),
                                image.getCreatedAt()
                        ))
                        .toList();

        return new CustomerServiceDetailResponse(
                service.getServiceId(),
                service.getServiceName(),
                service.getDescription(),
                service.getImageUrl(),
                service.getPrice(),
                service.getDurationMinutes(),
                service.getCategory() == null
                        ? null
                        : service.getCategory().getId(),
                service.getCategory() == null
                        ? null
                        : service.getCategory().getName(),
                service.getAudience() == null
                        ? null
                        : service.getAudience().getAudienceId(),
                service.getAudience() == null
                        ? null
                        : service.getAudience().getName(),
                providerSummary,
                portfolioImages,
                galleryImages
        );
    }
}
