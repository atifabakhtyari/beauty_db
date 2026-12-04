package com.beautybooking.beauty_booking.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * A provider's date-specific schedule override (closed day or custom hours).
 * Intervals for CUSTOM_HOURS are stored in ProviderScheduleExceptionInterval.
 */
@Entity
@Table(name = "provider_schedule_exceptions", schema = "public")
public class ProviderScheduleException {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "exception_id")
    private Long exceptionId;

    @Column(name = "provider_id", nullable = false)
    private Long providerId;

    @Column(name = "exception_date", nullable = false)
    private LocalDate exceptionDate;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "exception_type", nullable = false,
            columnDefinition = "schedule_exception_type")
    private ScheduleExceptionType exceptionType;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    public ProviderScheduleException() {
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = OffsetDateTime.now();
        }
    }

    public Long getExceptionId() {
        return exceptionId;
    }

    public Long getProviderId() {
        return providerId;
    }

    public void setProviderId(Long providerId) {
        this.providerId = providerId;
    }

    public LocalDate getExceptionDate() {
        return exceptionDate;
    }

    public void setExceptionDate(LocalDate exceptionDate) {
        this.exceptionDate = exceptionDate;
    }

    public ScheduleExceptionType getExceptionType() {
        return exceptionType;
    }

    public void setExceptionType(ScheduleExceptionType exceptionType) {
        this.exceptionType = exceptionType;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
