package com.asor.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.asor.domain.Event;
import com.asor.domain.EventStatus;

import jakarta.persistence.LockModeType;

public interface EventRepository extends JpaRepository<Event, Long>, JpaSpecificationExecutor<Event> {

    Optional<Event> findFirstByStatusAndStartTimeAfterOrderByStartTimeAsc(EventStatus status, Instant after);

    List<Event> findByStatusAndStartTimeAfterOrderByStartTimeAsc(EventStatus status, Instant after, Pageable pageable);

    Page<Event> findByOrganizerId(Long organizerId, Pageable pageable);

    /** Shared lock: many bookings can proceed together, but an event cancellation (exclusive lock) must wait. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select e from Event e where e.id = :id")
    Optional<Event> findByIdForShare(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Event e where e.id = :id")
    Optional<Event> findByIdForUpdate(@Param("id") Long id);
}
