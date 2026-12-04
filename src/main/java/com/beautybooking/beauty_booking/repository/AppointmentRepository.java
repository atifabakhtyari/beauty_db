package com.beautybooking.beauty_booking.repository;

import com.beautybooking.beauty_booking.entity.Appointment;
import com.beautybooking.beauty_booking.entity.AppointmentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

public interface AppointmentRepository
        extends JpaRepository<Appointment, Long> {

    // رزروهای تأییدشده‌ای که با بازه درخواستی هم‌پوشانی دارند.
    @Query("""
            select a
            from Appointment a
            where a.providerId = :providerId
              and a.status = :status
              and a.startAt < :to
              and a.endAt > :from
            order by a.startAt asc
            """)
    List<Appointment> findOverlapping(
            @Param("providerId") Long providerId,
            @Param("status") AppointmentStatus status,
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to
    );

    @Query("""
            select a
            from Appointment a
            where a.providerId = :providerId
              and a.status = :status
              and a.appointmentId <> :excludeId
              and a.startAt < :to
              and a.endAt > :from
            """)
    List<Appointment> findOverlappingExcluding(
            @Param("providerId") Long providerId,
            @Param("status") AppointmentStatus status,
            @Param("excludeId") Long excludeId,
            @Param("from") OffsetDateTime from,
            @Param("to") OffsetDateTime to
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Appointment a where a.appointmentId = :id")
    Optional<Appointment> findByIdForUpdate(@Param("id") Long id);

    long countByCustomerIdAndStatus(
            Long customerId,
            AppointmentStatus status
    );

    long countByCustomerIdAndStatusAndStartAtGreaterThanEqual(
            Long customerId,
            AppointmentStatus status,
            OffsetDateTime startAt
    );
}
