package com.asor.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.asor.domain.Event;
import com.asor.domain.EventStatus;
import com.asor.domain.TicketCategory;
import com.asor.domain.Venue;
import com.asor.dto.EventDtos.EventDetailResponse;
import com.asor.dto.EventDtos.EventSummaryResponse;
import com.asor.dto.EventDtos.TicketCategoryResponse;
import com.asor.dto.EventDtos.VenueResponse;

import lombok.RequiredArgsConstructor;

/** Entity -> DTO conversion. Call inside a transaction (lazy relations are read here). */
@Component
@RequiredArgsConstructor
public class EventMapper {

    private final FileStorageService storage;
    private final Clock clock;

    public VenueResponse toVenue(Venue v) {
        return new VenueResponse(v.getId(), v.getName(), v.getAddress(), v.getCity(), v.getCapacity(),
                v.getDescription());
    }

    public EventSummaryResponse toSummary(Event e, Map<Long, Integer> available) {
        int total = available.values().stream().mapToInt(Integer::intValue).sum();
        BigDecimal minPrice = e.getCategories().stream()
                .map(TicketCategory::getPrice)
                .min(Comparator.naturalOrder())
                .orElse(null);
        return new EventSummaryResponse(
                e.getId(), e.getTitle(), e.getCategory(), e.getStatus(), storage.publicUrl(e.getImageUrl()),
                e.getStartTime(), e.getEndTime(), e.getVenue().getName(), e.getVenue().getCity(),
                minPrice, total, total == 0 && !e.getCategories().isEmpty());
    }

    public EventDetailResponse toDetail(Event e, Map<Long, Integer> available) {
        List<TicketCategoryResponse> cats = e.getCategories().stream()
                .map(c -> new TicketCategoryResponse(c.getId(), c.getName(), c.getType(), c.getPrice(),
                        c.getCapacity(), available.getOrDefault(c.getId(), 0), c.getRowCount(),
                        c.getSeatsPerRow()))
                .toList();
        int total = available.values().stream().mapToInt(Integer::intValue).sum();
        boolean soldOut = !cats.isEmpty() && total == 0;
        boolean bookable = e.getStatus() == EventStatus.PUBLISHED
                && e.getStartTime().isAfter(clock.instant()) && !soldOut;
        return new EventDetailResponse(
                e.getId(), e.getTitle(), e.getDescription(), e.getCategory(), e.getStatus(),
                storage.publicUrl(e.getImageUrl()), e.getStartTime(), e.getEndTime(), toVenue(e.getVenue()),
                e.getOrganizer().getName(), bookable, soldOut, cats);
    }
}
