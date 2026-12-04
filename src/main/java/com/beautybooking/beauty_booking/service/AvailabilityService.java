package com.beautybooking.beauty_booking.service;

import com.beautybooking.beauty_booking.dto.AvailabilityResponse;
import com.beautybooking.beauty_booking.dto.TimeSlotResponse;
import com.beautybooking.beauty_booking.entity.Appointment;
import com.beautybooking.beauty_booking.entity.AppointmentStatus;
import com.beautybooking.beauty_booking.entity.Provider;
import com.beautybooking.beauty_booking.entity.ProviderApprovalStatus;
import com.beautybooking.beauty_booking.entity.ProviderScheduleException;
import com.beautybooking.beauty_booking.entity.ProviderService;
import com.beautybooking.beauty_booking.entity.ScheduleExceptionType;
import com.beautybooking.beauty_booking.entity.User;
import com.beautybooking.beauty_booking.exception.BusinessException;
import com.beautybooking.beauty_booking.exception.ResourceNotFoundException;
import com.beautybooking.beauty_booking.repository.AppointmentRepository;
import com.beautybooking.beauty_booking.repository.ProviderRepository;
import com.beautybooking.beauty_booking.repository.ProviderScheduleExceptionIntervalRepository;
import com.beautybooking.beauty_booking.repository.ProviderScheduleExceptionRepository;
import com.beautybooking.beauty_booking.repository.ProviderServiceRepository;
import com.beautybooking.beauty_booking.repository.UserRepository;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Database-driven availability calculation.
 *
 * Slot rule: the appointment may start every 30 minutes on the clock
 * (the project specification uses 30-minute start intervals). Availability
 * is derived from working_hours, provider_schedule_exceptions and confirmed
 * BOOKED appointments only; pending quotes never block a slot.
 */
@Service
public class AvailabilityService {

    public static final ZoneId PROVIDER_ZONE = ZoneId.of("Asia/Tehran");
    public static final int SLOT_INTERVAL_MINUTES = 30;
    public static final BigDecimal DEFAULT_RATING = BigDecimal.ZERO;

    private final ProviderRepository providerRepository;
    private final ProviderServiceRepository serviceRepository;
    private final AppointmentRepository appointmentRepository;
    private final ProviderScheduleExceptionRepository exceptionRepository;
    private final ProviderScheduleExceptionIntervalRepository intervalRepository;
    private final UserRepository userRepository;
    private final JdbcTemplate jdbc;

    public AvailabilityService(
            ProviderRepository providerRepository,
            ProviderServiceRepository serviceRepository,
            AppointmentRepository appointmentRepository,
            ProviderScheduleExceptionRepository exceptionRepository,
            ProviderScheduleExceptionIntervalRepository intervalRepository,
            UserRepository userRepository,
            JdbcTemplate jdbc
    ) {
        this.providerRepository = providerRepository;
        this.serviceRepository = serviceRepository;
        this.appointmentRepository = appointmentRepository;
        this.exceptionRepository = exceptionRepository;
        this.intervalRepository = intervalRepository;
        this.userRepository = userRepository;
        this.jdbc = jdbc;
    }

    public Provider requireEligibleProvider(Long providerId) {

        if (providerId == null) {
            throw new BusinessException("انتخاب ارائه‌دهنده الزامی است.");
        }

        Provider provider = providerRepository
                .findByProviderIdAndActiveTrueAndApprovalStatus(
                        providerId,
                        ProviderApprovalStatus.APPROVED
                )
                .orElseThrow(() -> new ResourceNotFoundException(
                        "ارائه‌دهنده موردنظر پیدا نشد یا در دسترس نیست."
                ));

        User owner = userRepository.findById(provider.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "ارائه‌دهنده موردنظر پیدا نشد یا در دسترس نیست."
                ));

        if (!owner.isActive()) {
            throw new ResourceNotFoundException(
                    "ارائه‌دهنده موردنظر پیدا نشد یا در دسترس نیست."
            );
        }

        return provider;
    }

    /**
     * Every selected service must exist, be published and belong to the
     * requested provider. The original selection order is preserved.
     */
    public List<ProviderService> requireServicesOfProvider(
            Long providerId,
            List<Long> serviceIds
    ) {

        if (serviceIds == null || serviceIds.isEmpty()) {
            throw new BusinessException("انتخاب حداقل یک خدمت الزامی است.");
        }

        List<Long> distinctIds = new ArrayList<>(
                new LinkedHashSet<>(serviceIds)
        );

        Map<Long, ProviderService> servicesById =
                serviceRepository.findAllByServiceIdIn(distinctIds)
                        .stream()
                        .collect(Collectors.toMap(
                                ProviderService::getServiceId,
                                Function.identity()
                        ));

        List<ProviderService> result = new ArrayList<>();

        for (Long serviceId : distinctIds) {

            ProviderService service = servicesById.get(serviceId);

            if (service == null) {
                throw new BusinessException(
                        "خدمت با شناسه " + serviceId + " وجود ندارد."
                );
            }

            if (!service.getProviderId().equals(providerId)) {
                throw new BusinessException(
                        "همه خدمات انتخاب‌شده باید متعلق به یک ارائه‌دهنده باشند."
                );
            }

            if (!service.isActive()) {
                throw new BusinessException(
                        "خدمت \"" + service.getServiceName()
                                + "\" در حال حاضر قابل رزرو نیست."
                );
            }

            result.add(service);
        }

        return result;
    }

    @Transactional(readOnly = true)
    public AvailabilityResponse checkAvailability(
            Long providerId,
            List<Long> serviceIds,
            LocalDate date
    ) {

        Provider provider = requireEligibleProvider(providerId);

        if (date == null) {
            throw new BusinessException("تاریخ موردنظر الزامی است.");
        }

        if (date.isBefore(LocalDate.now(PROVIDER_ZONE))) {
            throw new BusinessException(
                    "امکان بررسی دسترس‌پذیری برای تاریخ گذشته وجود ندارد."
            );
        }

        List<ProviderService> services =
                requireServicesOfProvider(providerId, serviceIds);

        int totalDuration = services.stream()
                .mapToInt(ProviderService::getDurationMinutes)
                .sum();

        BigDecimal totalPrice = services.stream()
                .map(ProviderService::getPrice)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<TimeSlotResponse> slots = findSlots(
                provider,
                date,
                totalDuration
        );

        return new AvailabilityResponse(
                provider.getProviderId(),
                provider.getProviderName(),
                date,
                totalDuration,
                totalPrice,
                slots
        );
    }

    @Transactional(readOnly = true)
    public List<TimeSlotResponse> findSlots(
            Provider provider,
            LocalDate date,
            int durationMinutes
    ) {

        List<TimeRange> windows = resolveWindows(
                provider.getProviderId(),
                date
        );

        OffsetDateTime dayStart = date
                .atStartOfDay(PROVIDER_ZONE)
                .toOffsetDateTime();
        OffsetDateTime dayEnd = date
                .plusDays(1)
                .atStartOfDay(PROVIDER_ZONE)
                .toOffsetDateTime();

        List<Appointment> booked = appointmentRepository.findOverlapping(
                provider.getProviderId(),
                AppointmentStatus.BOOKED,
                dayStart,
                dayEnd
        );

        OffsetDateTime now = OffsetDateTime.now(PROVIDER_ZONE);

        List<TimeSlotResponse> slots = new ArrayList<>();

        for (TimeRange window : windows) {

            LocalTime candidate = alignUpToSlotGrid(window.start());

            while (true) {

                long candidateSeconds =
                        candidate.toSecondOfDay()
                                + (long) durationMinutes * 60;

                if (candidateSeconds > window.end().toSecondOfDay()) {
                    break;
                }

                OffsetDateTime slotStart = LocalDateTime
                        .of(date, candidate)
                        .atZone(PROVIDER_ZONE)
                        .toOffsetDateTime();

                OffsetDateTime slotEnd =
                        slotStart.plusMinutes(durationMinutes);

                if (slotStart.isAfter(now)
                        && !overlapsAnyBooked(slotStart, slotEnd, booked)) {

                    slots.add(new TimeSlotResponse(slotStart, slotEnd));
                }

                candidate = candidate.plusMinutes(SLOT_INTERVAL_MINUTES);
            }
        }

        slots.sort(Comparator.comparing(TimeSlotResponse::startAt));

        return slots;
    }

    /**
     * Re-checks one exact start time against working hours, exceptions and
     * confirmed bookings. Used when creating a quote and before confirming
     * a payment (the appointment itself is excluded from the conflict set).
     */
    @Transactional(readOnly = true)
    public boolean isSlotAvailable(
            Provider provider,
            OffsetDateTime startAt,
            int durationMinutes,
            Long excludeAppointmentId
    ) {

        if (startAt == null || durationMinutes <= 0) {
            return false;
        }

        OffsetDateTime now = OffsetDateTime.now(PROVIDER_ZONE);

        if (!startAt.isAfter(now)) {
            return false;
        }

        ZonedDateTime localStart = startAt.atZoneSameInstant(PROVIDER_ZONE);

        LocalDate date = localStart.toLocalDate();
        LocalTime startTime = localStart.toLocalTime();

        if (startTime.getSecond() != 0 || startTime.getNano() != 0) {
            return false;
        }

        if (!isOnSlotGrid(startTime)) {
            return false;
        }

        List<TimeRange> windows = resolveWindows(
                provider.getProviderId(),
                date
        );

        LocalTime endTime = startTime.plusMinutes(durationMinutes);

        boolean fitsWorkingWindow = windows.stream().anyMatch(window ->
                !startTime.isBefore(window.start())
                        && !endTime.isAfter(window.end())
        );

        if (!fitsWorkingWindow) {
            return false;
        }

        OffsetDateTime endAt = startAt.plusMinutes(durationMinutes);

        List<Appointment> conflicts = excludeAppointmentId == null
                ? appointmentRepository.findOverlapping(
                        provider.getProviderId(),
                        AppointmentStatus.BOOKED,
                        startAt,
                        endAt
                )
                : appointmentRepository.findOverlappingExcluding(
                        provider.getProviderId(),
                        AppointmentStatus.BOOKED,
                        excludeAppointmentId,
                        startAt,
                        endAt
                );

        return conflicts.isEmpty();
    }

    /**
     * Prevents confirming a payment for a slot that is already in the past
     * or no longer matches the provider's schedule.
     */
    public void requireStillAvailable(
            Provider provider,
            OffsetDateTime startAt,
            int durationMinutes,
            Long excludeAppointmentId
    ) {
        if (!isSlotAvailable(
                provider,
                startAt,
                durationMinutes,
                excludeAppointmentId
        )) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "زمان انتخاب‌شده دیگر در دسترس نیست."
            );
        }
    }

    // ------------------------------------------------------------------

    private List<TimeRange> resolveWindows(Long providerId, LocalDate date) {

        ProviderScheduleException exception = exceptionRepository
                .findByProviderIdAndExceptionDate(providerId, date)
                .orElse(null);

        if (exception != null) {

            if (exception.getExceptionType()
                    == ScheduleExceptionType.CLOSED) {
                return List.of();
            }

            return intervalRepository
                    .findByExceptionIdOrderByStartTimeAsc(
                            exception.getExceptionId()
                    )
                    .stream()
                    .map(interval -> new TimeRange(
                            interval.getStartTime(),
                            interval.getEndTime()
                    ))
                    .toList();
        }

        String sql = """
                SELECT start_time, end_time
                FROM public.working_hours
                WHERE provider_id = ?
                  AND day_of_week = CAST(? AS week_day)
                ORDER BY start_time ASC
                """;

        return jdbc.query(
                sql,
                (rs, rowNumber) -> new TimeRange(
                        rs.getObject("start_time", LocalTime.class),
                        rs.getObject("end_time", LocalTime.class)
                ),
                providerId,
                date.getDayOfWeek().name()
        );
    }

    private LocalTime alignUpToSlotGrid(LocalTime time) {

        long minutes = (long) time.getHour() * 60 + time.getMinute();

        if (time.getSecond() > 0 || time.getNano() > 0) {
            minutes += 1;
        }

        long remainder = minutes % SLOT_INTERVAL_MINUTES;

        if (remainder != 0) {
            minutes += SLOT_INTERVAL_MINUTES - remainder;
        }

        if (minutes >= 24 * 60) {
            return LocalTime.MAX;
        }

        return LocalTime.of((int) (minutes / 60), (int) (minutes % 60));
    }

    private boolean isOnSlotGrid(LocalTime time) {
        return ((time.getHour() * 60 + time.getMinute())
                % SLOT_INTERVAL_MINUTES) == 0;
    }

    private boolean overlapsAnyBooked(
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            List<Appointment> booked
    ) {
        return booked.stream().anyMatch(appointment ->
                startAt.toInstant().isBefore(appointment.getEndAt().toInstant())
                        && endAt.toInstant()
                        .isAfter(appointment.getStartAt().toInstant())
        );
    }

    private record TimeRange(LocalTime start, LocalTime end) {
    }
}
