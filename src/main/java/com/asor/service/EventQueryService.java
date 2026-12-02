package com.asor.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.asor.domain.Event;
import com.asor.domain.EventCategory;
import com.asor.domain.EventStatus;
import com.asor.domain.Seat;
import com.asor.domain.TicketType;
import com.asor.dto.EventDtos.AvailabilityResponse;
import com.asor.dto.EventDtos.CategoryAvailability;
import com.asor.dto.EventDtos.EventDetailResponse;
import com.asor.dto.EventDtos.EventSummaryResponse;
import com.asor.dto.EventDtos.SeatResponse;
import com.asor.dto.PageResponse;
import com.asor.exception.ApiException;
import com.asor.repository.EventRepository;
import com.asor.repository.SeatRepository;

import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;

/** Read side for the public pages: event list, next event, event details, seat map, availability. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EventQueryService {

    private final EventRepository eventRepository;
    private final SeatRepository seatRepository;
    private final AvailabilityService availabilityService;
    private final EventMapper mapper;
    private final Clock clock;

    public PageResponse<EventSummaryResponse> search(EventCategory category, String city, String q,
                                                     Instant from, Instant to, boolean includePast,
                                                     int page, int size) {
        Instant now = clock.instant();
        Specification<Event> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("status"), EventStatus.PUBLISHED));
            if (!includePast) {
                p.add(cb.greaterThan(root.get("endTime"), now));
            }
            if (category != null) {
                p.add(cb.equal(root.get("category"), category));
            }
            if (city != null && !city.isBlank()) {
                p.add(cb.equal(cb.lower(root.join("venue").get("city")), city.trim().toLowerCase()));
            }
            if (q != null && !q.isBlank()) {
                String like = "%" + escapeLike(q.trim().toLowerCase()) + "%";
                p.add(cb.like(cb.lower(root.get("title")), like, '\\'));
            }
            if (from != null) {
                p.add(cb.greaterThanOrEqualTo(root.get("startTime"), from));
            }
            if (to != null) {
                p.add(cb.lessThanOrEqualTo(root.get("startTime"), to));
            }
            return cb.and(p.toArray(Predicate[]::new));
        };
        Page<Event> result = eventRepository.findAll(spec,
                PageRequest.of(Math.max(page, 0), clamp(size), Sort.by("startTime").ascending()));
        return PageResponse.of(result, toSummaries(result.getContent()));
    }

    /** The soonest upcoming published event: powers the "Next event" banner. */
    public Optional<EventSummaryResponse> nextEvent() {
        return eventRepository
                .findFirstByStatusAndStartTimeAfterOrderByStartTimeAsc(EventStatus.PUBLISHED, clock.instant())
                .map(e -> toSummaries(List.of(e)).get(0));
    }

    public List<EventSummaryResponse> upcoming(int limit) {
        List<Event> events = eventRepository.findByStatusAndStartTimeAfterOrderByStartTimeAsc(
                EventStatus.PUBLISHED, clock.instant(), PageRequest.of(0, clamp(limit)));
        return toSummaries(events);
    }

    public EventDetailResponse detail(Long id) {
        Event e = loadPublic(id);
        return mapper.toDetail(e, availabilityService.forEvent(e));
    }

    public AvailabilityResponse availability(Long id) {
        Event e = loadPublic(id);
        Map<Long, Integer> available = availabilityService.forEvent(e);
        List<CategoryAvailability> cats = e.getCategories().stream()
                .map(c -> new CategoryAvailability(c.getId(), c.getCapacity(), available.getOrDefault(c.getId(), 0)))
                .toList();
        return new AvailabilityResponse(e.getId(), cats);
    }

    public List<SeatResponse> seats(Long eventId, Long categoryId) {
        Event e = loadPublic(eventId);
        if (categoryId != null) {
            boolean seated = e.getCategories().stream()
                    .anyMatch(c -> c.getId().equals(categoryId) && c.getType() == TicketType.SEATED);
            if (!seated) {
                throw ApiException.notFound("Seated category not found for this event");
            }
        }
        List<Seat> seats = categoryId == null
                ? seatRepository.findByEventIdOrderByRowIndexAscSeatNumberAsc(eventId)
                : seatRepository.findByEventIdAndCategoryIdOrderByRowIndexAscSeatNumberAsc(eventId, categoryId);
        return seats.stream()
                .map(s -> new SeatResponse(s.getId(), s.getCategory().getId(), s.getRowLabel(), s.getRowIndex(),
                        s.getSeatNumber(), s.getStatus()))
                .toList();
    }

    /** Draft events are invisible to the public; cancelled ones stay visible (with status CANCELLED). */
    public Event loadPublic(Long id) {
        return eventRepository.findById(id)
                .filter(e -> e.getStatus() != EventStatus.DRAFT)
                .orElseThrow(() -> ApiException.notFound("Event not found"));
    }

    public List<EventSummaryResponse> toSummaries(List<Event> events) {
        Map<Long, Map<Long, Integer>> availability = availabilityService.forEvents(events);
        return events.stream().map(e -> mapper.toSummary(e, availability.get(e.getId()))).toList();
    }

    private static int clamp(int size) {
        return Math.min(Math.max(size, 1), 50);
    }

    private static String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
