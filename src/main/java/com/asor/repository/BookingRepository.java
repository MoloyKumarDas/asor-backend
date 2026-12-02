package com.asor.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.asor.domain.Booking;
import com.asor.domain.BookingStatus;

import jakarta.persistence.LockModeType;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b where b.id = :id")
    Optional<Booking> findByIdForUpdate(@Param("id") Long id);

    boolean existsByReference(String reference);

    long countByUserIdAndStatus(Long userId, BookingStatus status);

    boolean existsByEventIdAndStatusIn(Long eventId, Collection<BookingStatus> statuses);

    Page<Booking> findByUserId(Long userId, Pageable pageable);

    Page<Booking> findByEventId(Long eventId, Pageable pageable);

    @Query("select b.id from Booking b where b.status = :status and b.expiresAt < :now")
    List<Long> findExpiredIds(@Param("status") BookingStatus status, @Param("now") Instant now);

    @Query("select b.id from Booking b where b.event.id = :eventId and b.status in :statuses")
    List<Long> findIdsByEventAndStatuses(@Param("eventId") Long eventId,
                                         @Param("statuses") Collection<BookingStatus> statuses);

    long countByEventIdAndStatus(Long eventId, BookingStatus status);

    @Query("select coalesce(sum(b.totalAmount), 0) from Booking b where b.event.id = :eventId and b.status = :status")
    BigDecimal sumTotal(@Param("eventId") Long eventId, @Param("status") BookingStatus status);

    @Query("select count(i) from BookingItem i where i.booking.event.id = :eventId and i.booking.status = :status")
    long countTickets(@Param("eventId") Long eventId, @Param("status") BookingStatus status);
}
