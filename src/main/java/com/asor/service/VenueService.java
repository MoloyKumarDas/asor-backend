package com.asor.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.asor.domain.Venue;
import com.asor.dto.EventDtos.VenueRequest;
import com.asor.dto.EventDtos.VenueResponse;
import com.asor.repository.VenueRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class VenueService {

    private final VenueRepository venueRepository;
    private final EventMapper mapper;

    @Transactional(readOnly = true)
    public List<VenueResponse> list() {
        return venueRepository.findAllByOrderByCityAscNameAsc().stream().map(mapper::toVenue).toList();
    }

    @Transactional
    public VenueResponse create(VenueRequest req) {
        Venue v = new Venue();
        v.setName(req.name().trim());
        v.setAddress(req.address().trim());
        v.setCity(req.city().trim());
        v.setCapacity(req.capacity());
        v.setDescription(req.description());
        return mapper.toVenue(venueRepository.save(v));
    }
}
