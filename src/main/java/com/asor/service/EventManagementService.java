package com.asor.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.asor.domain.BookingStatus;
import com.asor.domain.Event;
import com.asor.domain.EventStatus;
import com.asor.domain.Seat;
import com.asor.domain.TicketCategory;
import com.asor.domain.TicketType;
import com.asor.domain.Venue;
import com.asor.dto.BookingDtos.BookingResponse;
import com.asor.dto.EventDtos.CreateEventRequest;
import com.asor.dto.EventDtos.EventDetailResponse;
import com.asor.dto.EventDtos.EventStatsResponse;
import com.asor.dto.EventDtos.EventSummaryResponse;
import com.asor.dto.EventDtos.TicketCategoryRequest;
import com.asor.dto.EventDtos.UpdateEventRequest;
import com.asor.dto.PageResponse;
import com.asor.exception.ApiException;
import com.asor.repository.BookingRepository;
import com.asor.repository.EventRepository;
import com.asor.repository.SeatRepository;
import com.asor.repository.UserRepository;
import com.asor.repository.VenueRepository;
import com.asor.security.AuthPrincipal;

import lombok.RequiredArgsConstructor;

/** Admin operations: create and manage events, ticket categories, pictures and see sales. */
@Service
@RequiredArgsConstructor
public class EventManagementService {

    private static final int MAX_SEATS_PER_CATEGORY = 5000;

    private final EventRepository eventRepository;
    private final VenueRepository venueRepository;
    private final UserRepository userRepository;
    private final SeatRepository seatRepository;
    private final BookingRepository bookingRepository;
    private final BookingService bookingService;
    private final AvailabilityService availabilityService;
    private final EventQueryService eventQueryService;
    private final EventMapper eventMapper;
    private final BookingMapper bookingMapper;
    private final FileStorageService storage;
    private final Clock clock;

    // ------------------------------------------------------------------ create / update

    @Transactional
    public EventDetailResponse create(AuthPrincipal principal, CreateEventRequest req) {
        Venue venue = venueRepository.findById(req.venueId())
                .orElseThrow(() -> ApiException.notFound("Venue not found"));
        validateTimes(req.startTime(), req.endTime());
        validateImageUrl(req.imageUrl());

        Event event = new Event();
        event.setTitle(req.title().trim());
        event.setDescription(req.description());
        event.setCategory(req.category());
        event.setImageUrl(blankToNull(req.imageUrl()));
        event.setStartTime(req.startTime());
        event.setEndTime(req.endTime());
        event.setVenue(venue);
        event.setOrganizer(userRepository.getReferenceById(principal.id()));
        event.setStatus(EventStatus.DRAFT);
        for (TicketCategoryRequest c : req.categories()) {
            event.getCategories().add(buildCategory(event, c));
        }
        validateCapacity(event, venue);

        eventRepository.saveAndFlush(event); // assigns ids to the event and its categories
        for (TicketCategory c : event.getCategories()) {
            generateSeats(event, c);
        }
        return detail(event);
    }

    @Transactional
    public EventDetailResponse update(AuthPrincipal principal, Long id, UpdateEventRequest req) {
        Event event = loadManageable(principal, id);
        requireNotCancelled(event);
        Instant now = clock.instant();
        if (event.getStatus() == EventStatus.PUBLISHED && !event.getEndTime().isAfter(now)) {
            throw ApiException.conflict("This event has already finished and can no longer be edited");
        }
        validateTimes(req.startTime(), req.endTime());
        validateImageUrl(req.imageUrl());

        // Rescheduling is allowed at any time, but the new start must be in the future.
        boolean startChanged = !req.startTime().equals(event.getStartTime());
        if (startChanged && !req.startTime().isAfter(now)) {
            throw ApiException.badRequest("The new start time must be in the future");
        }

        // A venue change is free for drafts. After publishing it is only allowed while nobody holds
        // or has bought tickets, so customers never end up with tickets for a different place.
        if (!event.getVenue().getId().equals(req.venueId())) {
            Venue venue = venueRepository.findById(req.venueId())
                    .orElseThrow(() -> ApiException.notFound("Venue not found"));
            if (event.getStatus() != EventStatus.DRAFT && bookingRepository.existsByEventIdAndStatusIn(id,
                    List.of(BookingStatus.PENDING, BookingStatus.CONFIRMED))) {
                throw ApiException.conflict(
                        "The venue cannot be changed because tickets are already booked for this event");
            }
            validateCapacity(event, venue);
            event.setVenue(venue);
        }
        event.setTitle(req.title().trim());
        event.setDescription(req.description());
        event.setCategory(req.category());
        event.setStartTime(req.startTime());
        event.setEndTime(req.endTime());
        if (req.imageUrl() != null && !req.imageUrl().isBlank()) {
            storage.deleteQuietly(event.getImageUrl());
            event.setImageUrl(req.imageUrl().trim());
        }
        return detail(event);
    }

    @Transactional
    public EventDetailResponse attachImage(AuthPrincipal principal, Long id, MultipartFile file) {
        Event event = loadManageable(principal, id);
        requireNotCancelled(event);
        String stored = storage.store(file);
        storage.deleteQuietly(event.getImageUrl());
        event.setImageUrl(stored);
        return detail(event);
    }

    // ------------------------------------------------------------------ ticket categories (draft only)

    @Transactional
    public EventDetailResponse addCategory(AuthPrincipal principal, Long id, TicketCategoryRequest req) {
        Event event = loadManageable(principal, id);
        requireDraft(event);
        TicketCategory category = buildCategory(event, req);
        event.getCategories().add(category);
        validateCapacity(event, event.getVenue());
        eventRepository.saveAndFlush(event);
        generateSeats(event, category);
        return detail(event);
    }

    @Transactional
    public EventDetailResponse removeCategory(AuthPrincipal principal, Long id, Long categoryId) {
        Event event = loadManageable(principal, id);
        requireDraft(event);
        TicketCategory category = event.getCategories().stream()
                .filter(c -> c.getId().equals(categoryId)).findFirst()
                .orElseThrow(() -> ApiException.notFound("Ticket category not found"));
        seatRepository.deleteByCategoryId(category.getId());
        event.getCategories().remove(category);
        return detail(event);
    }

    // ------------------------------------------------------------------ lifecycle

    @Transactional
    public EventDetailResponse publish(AuthPrincipal principal, Long id) {
        Event event = loadManageable(principal, id);
        if (event.getStatus() != EventStatus.DRAFT) {
            throw ApiException.conflict("Only draft events can be published");
        }
        if (event.getCategories().isEmpty()) {
            throw ApiException.badRequest("Add at least one ticket category before publishing");
        }
        if (!event.getStartTime().isAfter(clock.instant())) {
            throw ApiException.badRequest("The start time is in the past");
        }
        event.setStatus(EventStatus.PUBLISHED);
        return detail(event);
    }

    /** Cancels the event and every PENDING/CONFIRMED booking (tickets released, payments refunded). */
    @Transactional
    public EventDetailResponse cancel(AuthPrincipal principal, Long id) {
        loadManageable(principal, id); // permission check
        Event event = eventRepository.findByIdForUpdate(id) // exclusive lock: waits for in-flight bookings
                .orElseThrow(() -> ApiException.notFound("Event not found"));
        requireNotCancelled(event);
        event.setStatus(EventStatus.CANCELLED);
        List<Long> bookingIds = bookingRepository.findIdsByEventAndStatuses(id,
                List.of(BookingStatus.PENDING, BookingStatus.CONFIRMED));
        for (Long bookingId : bookingIds) {
            bookingService.cancelBySystem(bookingId);
        }
        return detail(event);
    }

    // ------------------------------------------------------------------ reads for the dashboard

    @Transactional(readOnly = true)
    public PageResponse<EventSummaryResponse> myEvents(AuthPrincipal principal, int page, int size) {
        PageRequest pr = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 50),
                Sort.by("startTime").descending());
        Page<Event> result = principal.isAdmin() ? eventRepository.findAll(pr)
                : eventRepository.findByOrganizerId(principal.id(), pr);
        return PageResponse.of(result, eventQueryService.toSummaries(result.getContent()));
    }

    @Transactional(readOnly = true)
    public EventDetailResponse manageDetail(AuthPrincipal principal, Long id) {
        return detail(loadManageable(principal, id));
    }

    @Transactional(readOnly = true)
    public PageResponse<BookingResponse> bookings(AuthPrincipal principal, Long id, int page, int size) {
        loadManageable(principal, id);
        Page<com.asor.domain.Booking> result = bookingRepository.findByEventId(id,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by("createdAt").descending()));
        return PageResponse.of(result, bookingMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public EventStatsResponse stats(AuthPrincipal principal, Long id) {
        loadManageable(principal, id);
        long confirmed = bookingRepository.countByEventIdAndStatus(id, BookingStatus.CONFIRMED);
        long pending = bookingRepository.countByEventIdAndStatus(id, BookingStatus.PENDING);
        long tickets = bookingRepository.countTickets(id, BookingStatus.CONFIRMED);
        BigDecimal revenue = bookingRepository.sumTotal(id, BookingStatus.CONFIRMED);
        return new EventStatsResponse(id, confirmed, pending, tickets, revenue);
    }

    // ------------------------------------------------------------------ helpers

    private EventDetailResponse detail(Event event) {
        return eventMapper.toDetail(event, availabilityService.forEvent(event));
    }

    private Event loadManageable(AuthPrincipal principal, Long id) {
        Event event = eventRepository.findById(id).orElseThrow(() -> ApiException.notFound("Event not found"));
        if (!principal.isAdmin() && !event.getOrganizer().getId().equals(principal.id())) {
            throw ApiException.forbidden("You can only manage your own events");
        }
        return event;
    }

    private static void requireDraft(Event event) {
        if (event.getStatus() != EventStatus.DRAFT) {
            throw ApiException.conflict("Ticket categories can only be changed while the event is a draft");
        }
    }

    private static void requireNotCancelled(Event event) {
        if (event.getStatus() == EventStatus.CANCELLED) {
            throw ApiException.conflict("This event is cancelled");
        }
    }

    private static void validateTimes(Instant start, Instant end) {
        if (!end.isAfter(start)) {
            throw ApiException.badRequest("End time must be after start time");
        }
    }

    private static void validateImageUrl(String url) {
        if (url != null && !url.isBlank() && !(url.startsWith("http://") || url.startsWith("https://"))) {
            throw ApiException.badRequest("imageUrl must be an http(s) URL. Upload a file with the image endpoint instead.");
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private TicketCategory buildCategory(Event event, TicketCategoryRequest r) {
        TicketCategory c = new TicketCategory();
        c.setEvent(event);
        c.setName(r.name().trim());
        c.setType(r.type());
        c.setPrice(r.price());
        if (r.type() == TicketType.SEATED) {
            if (r.rows() == null || r.seatsPerRow() == null) {
                throw ApiException.badRequest("Seated category \"" + r.name() + "\" needs rows and seatsPerRow");
            }
            int total = r.rows() * r.seatsPerRow();
            if (total > MAX_SEATS_PER_CATEGORY) {
                throw ApiException.badRequest("A category can have at most " + MAX_SEATS_PER_CATEGORY + " seats");
            }
            c.setRowCount(r.rows());
            c.setSeatsPerRow(r.seatsPerRow());
            c.setCapacity(total);
        } else {
            if (r.capacity() == null) {
                throw ApiException.badRequest("Standing category \"" + r.name() + "\" needs a capacity");
            }
            c.setCapacity(r.capacity());
        }
        return c;
    }

    private void validateCapacity(Event event, Venue venue) {
        int total = event.getCategories().stream().mapToInt(TicketCategory::getCapacity).sum();
        if (total > venue.getCapacity()) {
            throw ApiException.badRequest("Total tickets (" + total + ") exceed the venue capacity ("
                    + venue.getCapacity() + ")");
        }
    }

    private void generateSeats(Event event, TicketCategory category) {
        if (category.getType() != TicketType.SEATED) {
            return;
        }
        List<Seat> seats = new ArrayList<>(category.getCapacity());
        for (int row = 0; row < category.getRowCount(); row++) {
            String label = rowLabel(row);
            for (int n = 1; n <= category.getSeatsPerRow(); n++) {
                Seat s = new Seat();
                s.setEvent(event);
                s.setCategory(category);
                s.setRowIndex(row);
                s.setRowLabel(label);
                s.setSeatNumber(n);
                seats.add(s);
            }
        }
        seatRepository.saveAll(seats);
    }

    /** 0 -> A, 25 -> Z, 26 -> AA, 27 -> AB ... */
    static String rowLabel(int index) {
        StringBuilder sb = new StringBuilder();
        int i = index;
        do {
            sb.insert(0, (char) ('A' + i % 26));
            i = i / 26 - 1;
        } while (i >= 0);
        return sb.toString();
    }
}
