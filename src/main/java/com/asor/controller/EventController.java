package com.asor.controller;

import java.time.Instant;
import java.util.List;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.asor.domain.EventCategory;
import com.asor.dto.EventDtos.AvailabilityResponse;
import com.asor.dto.EventDtos.EventDetailResponse;
import com.asor.dto.EventDtos.EventSummaryResponse;
import com.asor.dto.EventDtos.SeatResponse;
import com.asor.dto.PageResponse;
import com.asor.service.EventQueryService;
import com.asor.service.SeatUpdateBroadcaster;

import lombok.RequiredArgsConstructor;

/** Public endpoints: anyone can browse events without logging in. */
@RestController
@RequestMapping("/api/events")
@RequiredArgsConstructor
public class EventController {

    private final EventQueryService eventQueryService;
    private final SeatUpdateBroadcaster broadcaster;

    /** Event list with filters: ?category=MUSIC_CONCERT&city=Dhaka&q=rock&from=...&to=...&page=0&size=12 */
    @GetMapping
    public PageResponse<EventSummaryResponse> list(
            @RequestParam(required = false) EventCategory category,
            @RequestParam(required = false) String city,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "false") boolean includePast,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size) {
        return eventQueryService.search(category, city, q, from, to, includePast, page, size);
    }

    /** The "Next event" banner. 204 No Content when nothing is scheduled. */
    @GetMapping("/next")
    public ResponseEntity<EventSummaryResponse> next() {
        return eventQueryService.nextEvent()
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/upcoming")
    public List<EventSummaryResponse> upcoming(@RequestParam(defaultValue = "6") int limit) {
        return eventQueryService.upcoming(limit);
    }

    /** Opened when the user clicks an event picture: full info, venue, ticket categories with availability. */
    @GetMapping("/{id}")
    public EventDetailResponse detail(@PathVariable Long id) {
        return eventQueryService.detail(id);
    }

    @GetMapping("/{id}/availability")
    public AvailabilityResponse availability(@PathVariable Long id) {
        return eventQueryService.availability(id);
    }

    /** Seat map. Omit categoryId to get every seat of the event. */
    @GetMapping("/{id}/seats")
    public List<SeatResponse> seats(@PathVariable Long id, @RequestParam(required = false) Long categoryId) {
        return eventQueryService.seats(id, categoryId);
    }

    /** Server-Sent Events: a "seats" message arrives whenever a seat of this event changes state. */
    @GetMapping(value = "/{id}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable Long id) {
        eventQueryService.loadPublic(id); // 404 for unknown/draft events
        return broadcaster.subscribe(id);
    }
}
