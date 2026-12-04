package com.beautybooking.beauty_booking.service;

import com.beautybooking.beauty_booking.dto.BookingDetailsResponse;
import com.beautybooking.beauty_booking.dto.BookingItemResponse;
import com.beautybooking.beauty_booking.dto.BookingQuoteResponse;
import com.beautybooking.beauty_booking.dto.CreateBookingQuoteRequest;
import com.beautybooking.beauty_booking.dto.PaymentAttemptRequest;
import com.beautybooking.beauty_booking.dto.PaymentAttemptResponse;
import com.beautybooking.beauty_booking.dto.PaymentReceiptResponse;
import com.beautybooking.beauty_booking.entity.Appointment;
import com.beautybooking.beauty_booking.entity.AppointmentItem;
import com.beautybooking.beauty_booking.entity.AppointmentStatus;
import com.beautybooking.beauty_booking.entity.Payment;
import com.beautybooking.beauty_booking.entity.PaymentStatus;
import com.beautybooking.beauty_booking.entity.Provider;
import com.beautybooking.beauty_booking.entity.ProviderService;
import com.beautybooking.beauty_booking.exception.BusinessException;
import com.beautybooking.beauty_booking.exception.ResourceNotFoundException;
import com.beautybooking.beauty_booking.repository.AppointmentItemRepository;
import com.beautybooking.beauty_booking.repository.AppointmentRepository;
import com.beautybooking.beauty_booking.repository.PaymentRepository;
import com.beautybooking.beauty_booking.repository.ProviderRepository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Quote creation, simulated payment confirmation and booking retrieval.
 *
 * A quote is an appointment in PENDING_PAYMENT that does not reserve the slot.
 * Only a successful simulated payment moves it to BOOKED, which is the status
 * protected by the database exclusion constraint.
 */
@Service
public class BookingService {

    private static final String CURRENCY = "IRR";
    private static final String GATEWAY_NAME = "SIMULATED";
    private static final String QUOTE_EXPIRED_REASON = "QUOTE_EXPIRED";

    private final AppointmentRepository appointmentRepository;
    private final AppointmentItemRepository itemRepository;
    private final PaymentRepository paymentRepository;
    private final ProviderRepository providerRepository;
    private final AvailabilityService availabilityService;
    private final CurrentUserService currentUserService;

    private final long quoteExpiryMinutes;

    public BookingService(
            AppointmentRepository appointmentRepository,
            AppointmentItemRepository itemRepository,
            PaymentRepository paymentRepository,
            ProviderRepository providerRepository,
            AvailabilityService availabilityService,
            CurrentUserService currentUserService,
            @Value("${app.booking.quote-expiry-minutes:15}")
            long quoteExpiryMinutes
    ) {
        this.appointmentRepository = appointmentRepository;
        this.itemRepository = itemRepository;
        this.paymentRepository = paymentRepository;
        this.providerRepository = providerRepository;
        this.availabilityService = availabilityService;
        this.currentUserService = currentUserService;
        this.quoteExpiryMinutes = quoteExpiryMinutes;
    }

    // ------------------------------------------------------------------
    // Quote
    // ------------------------------------------------------------------

    @Transactional
    public BookingQuoteResponse createQuote(CreateBookingQuoteRequest request) {

        Long customerId = currentUserService.requireCustomerId();

        if (request.startAt() == null) {
            throw new BusinessException("زمان شروع نوبت الزامی است.");
        }

        Provider provider = availabilityService.requireEligibleProvider(
                request.providerId()
        );

        List<ProviderService> services =
                availabilityService.requireServicesOfProvider(
                        provider.getProviderId(),
                        request.serviceIds()
                );

        int totalDuration = totalDuration(services);
        BigDecimal totalPrice = totalPrice(services);

        // Server-side re-check: the slot must still be free and inside the
        // provider's working hours at the moment the quote is created.
        if (!availabilityService.isSlotAvailable(
                provider,
                request.startAt(),
                totalDuration,
                null
        )) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "زمان انتخاب‌شده در دسترس نیست."
            );
        }

        OffsetDateTime now = OffsetDateTime.now(
                AvailabilityService.PROVIDER_ZONE
        );

        Appointment appointment = new Appointment();
        appointment.setCustomerId(customerId);
        appointment.setProviderId(provider.getProviderId());
        appointment.setStartAt(request.startAt());
        appointment.setEndAt(request.startAt().plusMinutes(totalDuration));
        appointment.setStatus(AppointmentStatus.PENDING_PAYMENT);
        appointment.setTotalPrice(totalPrice);
        appointment.setTotalDurationMinutes(totalDuration);
        appointment.setCustomerNote(normalizeNote(request.customerNote()));
        appointment.setExpiresAt(
                now.plusMinutes(quoteExpiryMinutes)
        );

        appointmentRepository.save(appointment);

        List<AppointmentItem> items = new ArrayList<>();

        for (int i = 0; i < services.size(); i++) {

            ProviderService service = services.get(i);

            AppointmentItem item = new AppointmentItem();
            item.setAppointmentId(appointment.getAppointmentId());
            item.setProviderId(provider.getProviderId());
            item.setServiceId(service.getServiceId());
            item.setServiceNameSnapshot(service.getServiceName());
            item.setCategorySnapshot(
                    service.getCategory() == null
                            ? null
                            : service.getCategory().getName()
            );
            item.setPriceSnapshot(service.getPrice());
            item.setDurationSnapshotMinutes(service.getDurationMinutes());
            item.setItemOrder(i + 1);

            items.add(item);
        }

        itemRepository.saveAll(items);

        return new BookingQuoteResponse(
                appointment.getAppointmentId(),
                appointment.getStatus().name(),
                provider.getProviderId(),
                provider.getProviderName(),
                appointment.getStartAt(),
                appointment.getEndAt(),
                totalDuration,
                totalPrice,
                CURRENCY,
                appointment.getExpiresAt(),
                items.stream().map(this::toItemResponse).toList()
        );
    }

    // ------------------------------------------------------------------
    // Payment simulation
    // ------------------------------------------------------------------

    // noRollbackFor keeps the lazy expiry cancellation when the expired quote
    // is rejected with 409. Other mutations only happen after all checks pass.
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public PaymentAttemptResponse pay(
            Long bookingId,
            PaymentAttemptRequest request
    ) {

        Long customerId = currentUserService.requireCustomerId();

        Appointment appointment = appointmentRepository
                .findByIdForUpdate(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "رزرو موردنظر پیدا نشد."
                ));

        // Ownership: another customer's booking is reported as not found so
        // the endpoint does not leak the existence of foreign bookings.
        if (!appointment.getCustomerId().equals(customerId)) {
            throw new ResourceNotFoundException("رزرو موردنظر پیدا نشد.");
        }

        if (appointment.getStatus() == AppointmentStatus.BOOKED
                || paymentRepository.existsByAppointmentIdAndStatus(
                        bookingId,
                        PaymentStatus.SUCCEEDED
                )) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "این رزرو قبلاً پرداخت شده است."
            );
        }

        if (appointment.getStatus() != AppointmentStatus.PENDING_PAYMENT) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "وضعیت این رزرو اجازه پرداخت نمی‌دهد."
            );
        }

        OffsetDateTime now = OffsetDateTime.now(
                AvailabilityService.PROVIDER_ZONE
        );

        if (appointment.getExpiresAt() != null
                && appointment.getExpiresAt().isBefore(now)) {

            markQuoteExpired(appointment, now);

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "مهلت پرداخت این پیش‌فاکتور به پایان رسیده است."
            );
        }

        boolean simulateFailure = request != null
                && Boolean.TRUE.equals(request.simulateFailure());

        Payment payment = new Payment();
        payment.setAppointmentId(appointment.getAppointmentId());
        // The amount always comes from the stored appointment; a value sent
        // by the client is never used.
        payment.setAmount(appointment.getTotalPrice());
        payment.setCurrency(CURRENCY);

        if (simulateFailure) {

            payment.setStatus(PaymentStatus.FAILED);
            payment.setGatewayName(GATEWAY_NAME);
            payment.setGatewayTransactionId(
                    "SIM-" + UUID.randomUUID()
            );

            paymentRepository.save(payment);

            return toPaymentResponse(payment, appointment, false);
        }

        // Success path: the slot is re-validated before confirming so a quote
        // that became stale cannot create two confirmed bookings.
        Provider provider = availabilityService.requireEligibleProvider(
                appointment.getProviderId()
        );

        availabilityService.requireStillAvailable(
                provider,
                appointment.getStartAt(),
                appointment.getTotalDurationMinutes(),
                appointment.getAppointmentId()
        );

        payment.setStatus(PaymentStatus.SUCCEEDED);
        payment.setGatewayName(GATEWAY_NAME);
        payment.setGatewayTransactionId("SIM-" + UUID.randomUUID());
        payment.setPaidAt(now);

        paymentRepository.save(payment);

        appointment.setStatus(AppointmentStatus.BOOKED);
        appointment.setExpiresAt(null);

        // Flush now so the exclusion constraint (concurrent booking for the
        // same slot) is evaluated inside this transaction and surfaces as a
        // 409 instead of a late commit-time failure.
        appointmentRepository.saveAndFlush(appointment);

        return toPaymentResponse(payment, appointment, true);
    }

    // ------------------------------------------------------------------
    // Booking retrieval
    // ------------------------------------------------------------------

    @Transactional
    public BookingDetailsResponse getBooking(Long bookingId) {

        Long customerId = currentUserService.requireCustomerId();

        Appointment appointment = appointmentRepository
                .findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "رزرو موردنظر پیدا نشد."
                ));

        if (!appointment.getCustomerId().equals(customerId)) {
            throw new ResourceNotFoundException("رزرو موردنظر پیدا نشد.");
        }

        OffsetDateTime now = OffsetDateTime.now(
                AvailabilityService.PROVIDER_ZONE
        );

        if (appointment.getStatus() == AppointmentStatus.PENDING_PAYMENT
                && appointment.getExpiresAt() != null
                && appointment.getExpiresAt().isBefore(now)) {

            markQuoteExpired(appointment, now);
        }

        List<BookingItemResponse> items = itemRepository
                .findByAppointmentIdOrderByItemOrderAsc(
                        appointment.getAppointmentId()
                )
                .stream()
                .map(this::toItemResponse)
                .toList();

        Payment payment = paymentRepository
                .findFirstByAppointmentIdOrderByCreatedAtDesc(
                        appointment.getAppointmentId()
                )
                .orElse(null);

        String providerName = providerRepository
                .findById(appointment.getProviderId())
                .map(Provider::getProviderName)
                .orElse(null);

        return new BookingDetailsResponse(
                appointment.getAppointmentId(),
                appointment.getStatus().name(),
                appointment.getProviderId(),
                providerName,
                appointment.getStartAt(),
                appointment.getEndAt(),
                appointment.getTotalDurationMinutes(),
                appointment.getTotalPrice(),
                payment == null || payment.getCurrency() == null
                        ? CURRENCY
                        : payment.getCurrency().trim(),
                appointment.getCreatedAt(),
                appointment.getExpiresAt(),
                items,
                payment == null ? null : toReceipt(payment)
        );
    }

    // ------------------------------------------------------------------

    private int totalDuration(List<ProviderService> services) {

        int total = 0;

        for (ProviderService service : services) {

            Integer duration = service.getDurationMinutes();

            if (duration == null || duration <= 0) {
                throw new BusinessException(
                        "مدت زمان خدمت \"" + service.getServiceName()
                                + "\" مشخص نشده است."
                );
            }

            total += duration;
        }

        return total;
    }

    private BigDecimal totalPrice(List<ProviderService> services) {

        return services.stream()
                .map(ProviderService::getPrice)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private String normalizeNote(String note) {

        if (note == null || note.isBlank()) {
            return null;
        }

        return note.trim();
    }

    private void markQuoteExpired(
            Appointment appointment,
            OffsetDateTime now
    ) {

        appointment.setStatus(AppointmentStatus.CANCELLED);
        appointment.setCancellationReason(QUOTE_EXPIRED_REASON);
        appointment.setCancelledBy(appointment.getCustomerId());
        appointment.setCancelledAt(now);
        appointment.setExpiresAt(null);

        appointmentRepository.saveAndFlush(appointment);
    }

    private BookingItemResponse toItemResponse(AppointmentItem item) {

        return new BookingItemResponse(
                item.getServiceId(),
                item.getServiceNameSnapshot(),
                item.getCategorySnapshot(),
                item.getPriceSnapshot(),
                item.getDurationSnapshotMinutes()
        );
    }

    private PaymentAttemptResponse toPaymentResponse(
            Payment payment,
            Appointment appointment,
            boolean confirmed
    ) {

        return new PaymentAttemptResponse(
                payment.getPaymentId(),
                appointment.getAppointmentId(),
                appointment.getStatus().name(),
                payment.getStatus().name(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getGatewayName(),
                payment.getGatewayTransactionId(),
                payment.getPaidAt(),
                confirmed
        );
    }

    private PaymentReceiptResponse toReceipt(Payment payment) {

        return new PaymentReceiptResponse(
                payment.getPaymentId(),
                payment.getStatus().name(),
                payment.getAmount(),
                payment.getCurrency(),
                payment.getGatewayName(),
                payment.getGatewayTransactionId(),
                payment.getPaidAt()
        );
    }
}
