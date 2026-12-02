package com.asor.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.asor.domain.TicketCategory;

import jakarta.persistence.LockModeType;

public interface TicketCategoryRepository extends JpaRepository<TicketCategory, Long> {

    /** Locks rows in id order so concurrent transactions can never deadlock on each other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from TicketCategory c where c.id in :ids order by c.id")
    List<TicketCategory> lockAllByIdIn(@Param("ids") Collection<Long> ids);
}
