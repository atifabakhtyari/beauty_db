
package com.beautybooking.beauty_booking.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * محدودکننده نرخ درخواست و تأیید کد بازیابی رمز.
 *
 * محدودیت‌ها برای همه ایمیل‌ها (ثبت‌شده و ثبت‌نشده) یکسان اعمال می‌شود
 * تا وجود یا عدم وجود حساب کاربری افشا نشود.
 *
 * توجه: این پیاده‌سازی در حافظه است و برای استقرار چندنمونه‌ای باید
 * با یک ذخیره‌گاه مشترک (مثلاً Redis) جایگزین شود.
 */
@Component
public class PasswordResetRateLimiter {

    private final long cooldownSeconds;
    private final int maxRequestsPerWindow;
    private final Duration requestWindow;
    private final int maxVerifyFailuresPerWindow;
    private final Duration verifyWindow;

    private final Map<String, Deque<Instant>> requestHistory =
            new ConcurrentHashMap<>();
    private final Map<String, Instant> lastRequestAt =
            new ConcurrentHashMap<>();
    private final Map<String, Deque<Instant>> verifyFailures =
            new ConcurrentHashMap<>();

    public PasswordResetRateLimiter(
            @Value("${app.password-reset.resend-cooldown-seconds:60}")
            long cooldownSeconds,
            @Value("${app.password-reset.max-requests-per-window:5}")
            int maxRequestsPerWindow,
            @Value("${app.password-reset.request-window-minutes:15}")
            long requestWindowMinutes,
            @Value("${app.password-reset.max-verify-failures-per-window:10}")
            int maxVerifyFailuresPerWindow,
            @Value("${app.password-reset.verify-window-minutes:15}")
            long verifyWindowMinutes
    ) {
        this.cooldownSeconds = cooldownSeconds;
        this.maxRequestsPerWindow = maxRequestsPerWindow;
        this.requestWindow = Duration.ofMinutes(requestWindowMinutes);
        this.maxVerifyFailuresPerWindow = maxVerifyFailuresPerWindow;
        this.verifyWindow = Duration.ofMinutes(verifyWindowMinutes);
    }

    public void assertRequestAllowed(String email) {

        Instant now = Instant.now();
        Instant last = lastRequestAt.get(email);

        if (last != null &&
                cooldownSeconds > 0 &&
                now.isBefore(last.plusSeconds(cooldownSeconds))) {

            throw tooManyRequests(
                    "درخواست کد بازیابی زودتر از موعد مجاز نیست."
            );
        }

        Deque<Instant> history = requestHistory.computeIfAbsent(
                email,
                key -> new ArrayDeque<>()
        );

        synchronized (history) {
            prune(history, now.minus(requestWindow));

            if (history.size() >= maxRequestsPerWindow) {
                throw tooManyRequests(
                        "تعداد درخواست‌های بازیابی رمز بیش از حد مجاز است."
                );
            }
        }
    }

    public void recordRequest(String email) {

        Instant now = Instant.now();

        lastRequestAt.put(email, now);

        Deque<Instant> history = requestHistory.computeIfAbsent(
                email,
                key -> new ArrayDeque<>()
        );

        synchronized (history) {
            prune(history, now.minus(requestWindow));
            history.addLast(now);
        }
    }

    public void assertVerifyAllowed(String email) {

        Instant now = Instant.now();
        Deque<Instant> failures = verifyFailures.computeIfAbsent(
                email,
                key -> new ArrayDeque<>()
        );

        synchronized (failures) {
            prune(failures, now.minus(verifyWindow));

            if (failures.size() >= maxVerifyFailuresPerWindow) {
                throw tooManyRequests(
                        "تعداد تلاش‌های ناموفق تأیید کد بیش از حد مجاز است."
                );
            }
        }
    }

    public void recordVerifyFailure(String email) {

        Instant now = Instant.now();
        Deque<Instant> failures = verifyFailures.computeIfAbsent(
                email,
                key -> new ArrayDeque<>()
        );

        synchronized (failures) {
            prune(failures, now.minus(verifyWindow));
            failures.addLast(now);
        }
    }

    public void recordVerifySuccess(String email) {
        verifyFailures.remove(email);
    }

    // فقط برای تست‌ها؛ وضعیت محدودکننده را پاک می‌کند.
    public void reset() {
        requestHistory.clear();
        lastRequestAt.clear();
        verifyFailures.clear();
    }

    private void prune(Deque<Instant> history, Instant cutoff) {
        while (!history.isEmpty() &&
                !history.peekFirst().isAfter(cutoff)) {
            history.removeFirst();
        }
    }

    private ResponseStatusException tooManyRequests(String reason) {
        return new ResponseStatusException(
                HttpStatus.TOO_MANY_REQUESTS,
                reason
        );
    }
}
