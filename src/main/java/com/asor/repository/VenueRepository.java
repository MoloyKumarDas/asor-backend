package com.asor.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.asor.domain.Venue;

public interface VenueRepository extends JpaRepository<Venue, Long> {

    List<Venue> findAllByOrderByCityAscNameAsc();
}
