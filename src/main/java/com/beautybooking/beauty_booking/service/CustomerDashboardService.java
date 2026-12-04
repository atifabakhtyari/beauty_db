package com.beautybooking.beauty_booking.service;

import com.beautybooking.beauty_booking.dto.CustomerBookingSummaryResponse;
import com.beautybooking.beauty_booking.dto.CustomerDashboardResponse;
import com.beautybooking.beauty_booking.dto.FeaturedProviderResponse;
import com.beautybooking.beauty_booking.dto.ServiceCategoryResponse;
import com.beautybooking.beauty_booking.dto.UpcomingBookingResponse;
import com.beautybooking.beauty_booking.entity.ProviderType;
import com.beautybooking.beauty_booking.repository.ServiceCategoryRepository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;

@Service
public class CustomerDashboardService {

    private static final int FEATURED_PROVIDER_LIMIT = 6;
    private static final int UPCOMING_BOOKING_LIMIT = 5;

    private final JdbcTemplate jdbc;
    private final ServiceCategoryRepository categoryRepository;
    private final CurrentUserService currentUserService;

    public CustomerDashboardService(
            JdbcTemplate jdbc,
            ServiceCategoryRepository categoryRepository,
            CurrentUserService currentUserService
    ) {
        this.jdbc = jdbc;
        this.categoryRepository = categoryRepository;
        this.currentUserService = currentUserService;
    }

    @Transactional(readOnly = true)
    public CustomerDashboardResponse getDashboard() {

        Long customerId = currentUserService.requireCustomerId();

        List<ServiceCategoryResponse> categories =
                categoryRepository.findTop200ByOrderByNameAsc()
                        .stream()
                        .map(category -> new ServiceCategoryResponse(
                                category.getId(),
                                category.getName()
                        ))
                        .toList();

        List<FeaturedProviderResponse> featuredProviders =
                loadFeaturedProviders();

        List<UpcomingBookingResponse> upcomingBookings =
                loadUpcomingBookings(customerId);

        CustomerBookingSummaryResponse summary =
                loadSummary(customerId);

        return new CustomerDashboardResponse(
                categories,
                featuredProviders,
                upcomingBookings,
                summary
        );
    }

    // "ویژه" = ارائه‌دهندگانی با بیشترین رزرو تأییدشده/تکمیل‌شده که
    // حداقل یک خدمت فعال دارند. این تعریف از داده موجود محاسبه می‌شود.
    private List<FeaturedProviderResponse> loadFeaturedProviders() {

        String sql = """
                SELECT p.provider_id,
                       p.provider_name,
                       p.provider_type::text AS provider_type,
                       p.city,
                       p.neighborhood,
                       p.cover_image_url,
                       COALESCE((
                           SELECT ROUND(AVG(r.rating)::numeric, 1)
                           FROM public.reviews r
                           WHERE r.provider_id = p.provider_id
                       ), 0) AS average_rating,
                       (
                           SELECT count(*)
                           FROM public.appointments a
                           WHERE a.provider_id = p.provider_id
                             AND a.status IN ('BOOKED', 'COMPLETED')
                       ) AS booking_count
                FROM public.providers p
                JOIN public.users u
                  ON u.user_id = p.user_id
                 AND u.is_active = TRUE
                WHERE p.is_active = TRUE
                  AND p.approval_status = 'APPROVED'
                  AND EXISTS (
                      SELECT 1
                      FROM public.services s
                      WHERE s.provider_id = p.provider_id
                        AND s.is_active = TRUE
                  )
                ORDER BY booking_count DESC,
                         average_rating DESC,
                         p.provider_id ASC
                LIMIT ?
                """;

        return jdbc.query(sql, this::mapFeaturedProvider,
                FEATURED_PROVIDER_LIMIT);
    }

    private FeaturedProviderResponse mapFeaturedProvider(
            ResultSet rs,
            int rowNumber
    ) throws SQLException {

        return new FeaturedProviderResponse(
                rs.getLong("provider_id"),
                rs.getString("provider_name"),
                ProviderType.valueOf(rs.getString("provider_type")),
                rs.getString("city"),
                rs.getString("neighborhood"),
                rs.getString("cover_image_url"),
                rs.getBigDecimal("average_rating"),
                rs.getLong("booking_count")
        );
    }

    private List<UpcomingBookingResponse> loadUpcomingBookings(
            Long customerId
    ) {

        String sql = """
                SELECT a.appointment_id,
                       a.provider_id,
                       p.provider_name,
                       a.start_at,
                       a.end_at,
                       a.total_price,
                       a.status::text AS appointment_status,
                       (
                           SELECT pay.status::text
                           FROM public.payments pay
                           WHERE pay.appointment_id = a.appointment_id
                           ORDER BY pay.created_at DESC
                           LIMIT 1
                       ) AS payment_status
                FROM public.appointments a
                JOIN public.providers p ON p.provider_id = a.provider_id
                WHERE a.customer_id = ?
                  AND a.status = 'BOOKED'
                  AND a.start_at >= now()
                ORDER BY a.start_at ASC
                LIMIT ?
                """;

        return jdbc.query(sql, (rs, rowNumber) ->
                new UpcomingBookingResponse(
                        rs.getLong("appointment_id"),
                        rs.getLong("provider_id"),
                        rs.getString("provider_name"),
                        rs.getObject("start_at", OffsetDateTime.class),
                        rs.getObject("end_at", OffsetDateTime.class),
                        rs.getBigDecimal("total_price"),
                        rs.getString("appointment_status"),
                        rs.getString("payment_status")
                ), customerId, UPCOMING_BOOKING_LIMIT);
    }

    private CustomerBookingSummaryResponse loadSummary(Long customerId) {

        String sql = """
                SELECT count(*) AS total_bookings,
                       count(*) FILTER (
                           WHERE status = 'BOOKED' AND start_at >= now()
                       ) AS upcoming_bookings,
                       count(*) FILTER (
                           WHERE status = 'COMPLETED'
                       ) AS completed_bookings,
                       count(*) FILTER (
                           WHERE status = 'CANCELLED'
                       ) AS cancelled_bookings
                FROM public.appointments
                WHERE customer_id = ?
                """;

        return jdbc.queryForObject(sql, (rs, rowNumber) ->
                new CustomerBookingSummaryResponse(
                        rs.getLong("total_bookings"),
                        rs.getLong("upcoming_bookings"),
                        rs.getLong("completed_bookings"),
                        rs.getLong("cancelled_bookings")
                ), customerId);
    }
}
