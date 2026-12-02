package com.asor.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.asor.domain.Seat;
import com.asor.domain.SeatStatus;

import jakarta.persistence.LockModeType;

public interface SeatRepository extends JpaRepository<Seat, Long> {

    /** SELECT ... FOR UPDATE in id order: the core of double-booking prevention. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Seat s where s.id in :ids order by s.id")
    List<Seat> lockAllByIdIn(@Param("ids") Collection<Long> ids);

    List<Seat> findByEventIdOrderByRowIndexAscSeatNumberAsc(Long eventId);

    List<Seat> findByEventIdAndCategoryIdOrderByRowIndexAscSeatNumberAsc(Long eventId, Long categoryId);

    @Query("""
            select new com.asor.repository.SeatCount(s.event.id, s.category.id, count(s))
            from Seat s
            where s.event.id in :eventIds and s.status = :status
            group by s.event.id, s.category.id
            """)
    List<SeatCount> countByEventsAndStatus(@Param("eventIds") Collection<Long> eventIds,
                                           @Param("status") SeatStatus status);

    @Modifying
    @Query("delete from Seat s where s.category.id = :categoryId")
    void deleteByCategoryId(@Param("categoryId") Long categoryId);
}
