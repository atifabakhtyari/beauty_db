package com.beautybooking.beauty_booking.service;

import com.beautybooking.beauty_booking.dto.WorkingHoursListResponse;
import com.beautybooking.beauty_booking.dto.WorkingHoursRequest;
import com.beautybooking.beauty_booking.dto.WorkingHoursResponse;
import com.beautybooking.beauty_booking.entity.Provider;
import com.beautybooking.beauty_booking.exception.BusinessException;
import com.beautybooking.beauty_booking.exception.ResourceNotFoundException;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Provider weekly working hours.
 *
 * POST creates a new interval and lets the database identity column generate
 * its id. PUT only updates an existing interval owned by the authenticated
 * provider and returns 404 for missing or foreign ids; it never creates.
 *
 * Future confirmed (BOOKED) appointments are never silently invalidated:
 * an update or delete that would leave a confirmed appointment outside the
 * weekly schedule is rejected with 409.
 */
@Service
public class WorkingHoursService {

    private final JdbcTemplate jdbc;
    private final CurrentUserService currentUserService;

    public WorkingHoursService(
            JdbcTemplate jdbc,
            CurrentUserService currentUserService
    ) {
        this.jdbc = jdbc;
        this.currentUserService = currentUserService;
    }

    @Transactional(readOnly = true)
    public WorkingHoursListResponse getWorkingHours() {

        Provider provider = currentUserService.requireProviderProfile();

        List<WorkingHoursResponse> items = load(provider.getProviderId())
                .stream()
                .sorted(Comparator
                        .comparing(WorkingHoursResponse::dayOfWeek)
                        .thenComparing(WorkingHoursResponse::startTime))
                .toList();

        return new WorkingHoursListResponse(items);
    }

    @Transactional
    public WorkingHoursResponse create(WorkingHoursRequest request) {

        Provider provider = currentUserService.requireProviderProfile();

        validateRequest(request);

        List<WorkingHoursResponse> existing =
                loadForUpdate(provider.getProviderId());

        List<WorkingRange> dayRanges = existing.stream()
                .filter(item -> item.dayOfWeek() == request.dayOfWeek())
                .map(item -> new WorkingRange(
                        item.startTime(),
                        item.endTime()
                ))
                .toList();

        checkOverlap(request, dayRanges);

        // The identity column generates the id; never accept it from the
        // client. Adding an interval cannot invalidate a confirmed booking,
        // so no booking-protection check is needed here.
        Long id = jdbc.queryForObject(
                """
                INSERT INTO public.working_hours
                    (provider_id, day_of_week, start_time, end_time)
                VALUES (?, CAST(? AS week_day), ?, ?)
                RETURNING working_hours_id
                """,
                Long.class,
                provider.getProviderId(),
                request.dayOfWeek().name(),
                request.startTime(),
                request.endTime()
        );

        return new WorkingHoursResponse(
                id,
                request.dayOfWeek(),
                request.startTime(),
                request.endTime()
        );
    }

    @Transactional
    public WorkingHoursResponse update(
            Long id,
            WorkingHoursRequest request
    ) {

        Provider provider = currentUserService.requireProviderProfile();

        validateId(id);
        validateRequest(request);

        List<WorkingHoursResponse> existing =
                loadForUpdate(provider.getProviderId());

        WorkingHoursResponse target = existing.stream()
                .filter(item -> item.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException(
                        "بازه کاری موردنظر پیدا نشد یا متعلق به شما نیست."
                ));

        List<WorkingRange> dayRanges = new ArrayList<>();

        for (WorkingHoursResponse item : existing) {
            if (item.dayOfWeek() == request.dayOfWeek()
                    && !item.id().equals(id)) {
                dayRanges.add(new WorkingRange(
                        item.startTime(),
                        item.endTime()
                ));
            }
        }

        checkOverlap(request, dayRanges);
        dayRanges.add(new WorkingRange(
                request.startTime(),
                request.endTime()
        ));

        protectConfirmedBookings(
                provider.getProviderId(),
                request.dayOfWeek(),
                dayRanges
        );

        // Moving an interval to another weekday must not silently invalidate
        // bookings that were covered by its old weekday schedule.
        if (target.dayOfWeek() != request.dayOfWeek()) {

            List<WorkingRange> oldDayRanges = existing.stream()
                    .filter(item -> item.dayOfWeek() == target.dayOfWeek()
                            && !item.id().equals(id))
                    .map(item -> new WorkingRange(
                            item.startTime(),
                            item.endTime()
                    ))
                    .toList();

            protectConfirmedBookings(
                    provider.getProviderId(),
                    target.dayOfWeek(),
                    oldDayRanges
            );
        }

        jdbc.update(
                """
                UPDATE public.working_hours
                SET day_of_week = CAST(? AS week_day),
                    start_time = ?,
                    end_time = ?
                WHERE working_hours_id = ?
                  AND provider_id = ?
                """,
                request.dayOfWeek().name(),
                request.startTime(),
                request.endTime(),
                id,
                provider.getProviderId()
        );

        return new WorkingHoursResponse(
                id,
                request.dayOfWeek(),
                request.startTime(),
                request.endTime()
        );
    }

    @Transactional
    public void delete(Long id) {

        Provider provider = currentUserService.requireProviderProfile();

        List<WorkingHoursResponse> existing =
                loadForUpdate(provider.getProviderId());

        WorkingHoursResponse target = existing.stream()
                .filter(item -> item.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException(
                        "بازه کاری موردنظر پیدا نشد یا متعلق به شما نیست."
                ));

        List<WorkingRange> dayRanges = existing.stream()
                .filter(item -> item.dayOfWeek() == target.dayOfWeek()
                        && !item.id().equals(id))
                .map(item -> new WorkingRange(
                        item.startTime(),
                        item.endTime()
                ))
                .toList();

        protectConfirmedBookings(
                provider.getProviderId(),
                target.dayOfWeek(),
                dayRanges
        );

        jdbc.update(
                """
                DELETE FROM public.working_hours
                WHERE working_hours_id = ? AND provider_id = ?
                """,
                id,
                provider.getProviderId()
        );
    }

    // ------------------------------------------------------------------

    private void validateId(Long id) {

        if (id == null || id <= 0) {
            throw new BusinessException("شناسه بازه کاری نامعتبر است.");
        }
    }

    private void validateRequest(WorkingHoursRequest request) {

        if (request == null
                || request.dayOfWeek() == null
                || request.startTime() == null
                || request.endTime() == null) {
            throw new BusinessException(
                    "روز هفته، ساعت شروع و ساعت پایان الزامی هستند."
            );
        }

        if (!request.startTime().isBefore(request.endTime())) {
            throw new BusinessException(
                    "ساعت پایان باید بعد از ساعت شروع باشد."
            );
        }
    }

    private void checkOverlap(
            WorkingHoursRequest request,
            List<WorkingRange> sameDay
    ) {

        boolean overlaps = sameDay.stream().anyMatch(range ->
                request.startTime().isBefore(range.end())
                        && request.endTime().isAfter(range.start())
        );

        if (overlaps) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "این بازه با یک بازه کاری دیگر در همان روز هم‌پوشانی دارد."
            );
        }
    }

    /**
     * Rejects changes that would place an already confirmed future booking
     * outside the provider's weekly schedule. Dates covered by a schedule
     * exception are skipped because weekly hours are not used for them.
     */
    private void protectConfirmedBookings(
            Long providerId,
            DayOfWeek dayOfWeek,
            List<WorkingRange> dayRanges
    ) {

        List<BookingRange> bookings = jdbc.query(
                """
                SELECT appointment_id, start_at, end_at
                FROM public.appointments
                WHERE provider_id = ?
                  AND status = 'BOOKED'
                  AND start_at > now()
                """,
                (rs, rowNumber) -> new BookingRange(
                        rs.getLong("appointment_id"),
                        rs.getObject("start_at", OffsetDateTime.class),
                        rs.getObject("end_at", OffsetDateTime.class)
                ),
                providerId
        );

        for (BookingRange booking : bookings) {

            ZonedDateTime localStart = booking.startAt()
                    .atZoneSameInstant(AvailabilityService.PROVIDER_ZONE);
            ZonedDateTime localEnd = booking.endAt()
                    .atZoneSameInstant(AvailabilityService.PROVIDER_ZONE);

            if (localStart.getDayOfWeek() != dayOfWeek) {
                continue;
            }

            boolean hasException = count(
                    """
                    SELECT count(*)
                    FROM public.provider_schedule_exceptions
                    WHERE provider_id = ? AND exception_date = ?
                    """,
                    providerId,
                    localStart.toLocalDate()
            ) > 0;

            if (hasException) {
                continue;
            }

            LocalTime start = localStart.toLocalTime();
            LocalTime end = localEnd.toLocalTime();

            boolean stillCovered = end.isAfter(start) && dayRanges.stream()
                    .anyMatch(range ->
                            !start.isBefore(range.start())
                                    && !end.isAfter(range.end())
                    );

            if (!stillCovered) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "این تغییر با رزروهای تأییدشده تداخل دارد."
                );
            }
        }
    }

    private List<WorkingHoursResponse> load(Long providerId) {

        return jdbc.query(
                """
                SELECT working_hours_id,
                       day_of_week::text AS day_of_week,
                       start_time,
                       end_time
                FROM public.working_hours
                WHERE provider_id = ?
                """,
                (rs, rowNumber) -> new WorkingHoursResponse(
                        rs.getLong("working_hours_id"),
                        DayOfWeek.valueOf(rs.getString("day_of_week")),
                        rs.getObject("start_time", LocalTime.class),
                        rs.getObject("end_time", LocalTime.class)
                ),
                providerId
        );
    }

    private List<WorkingHoursResponse> loadForUpdate(Long providerId) {

        return jdbc.query(
                """
                SELECT working_hours_id,
                       day_of_week::text AS day_of_week,
                       start_time,
                       end_time
                FROM public.working_hours
                WHERE provider_id = ?
                FOR UPDATE
                """,
                (rs, rowNumber) -> new WorkingHoursResponse(
                        rs.getLong("working_hours_id"),
                        DayOfWeek.valueOf(rs.getString("day_of_week")),
                        rs.getObject("start_time", LocalTime.class),
                        rs.getObject("end_time", LocalTime.class)
                ),
                providerId
        );
    }

    private long count(String sql, Object... args) {

        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0L : value;
    }

    private record WorkingRange(LocalTime start, LocalTime end) {
    }

    private record BookingRange(
            long appointmentId,
            OffsetDateTime startAt,
            OffsetDateTime endAt
    ) {
    }
}
