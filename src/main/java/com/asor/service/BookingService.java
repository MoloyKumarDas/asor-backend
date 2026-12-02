package com.asor.service;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.annotation.Transactional;

import com.asor.config.AppProperties;
import com.asor.domain.Booking;
import com.asor.domain.BookingItem;
import com.asor.domain.BookingStatus;
import com.asor.domain.Event;
import com.asor.domain.EventStatus;
import com.asor.domain.Payment;
import com.asor.domain.PaymentStatus;
import com.asor.domain.Seat;
import com.asor.domain.SeatStatus;
import com.asor.domain.TicketCategory;
import com.asor.domain.TicketType;
import com.asor.dto.BookingDtos.BookingResponse;
import com.asor.dto.BookingDtos.CreateBookingRequest;
import com.asor.dto.BookingDtos.PayRequest;
import com.asor.dto.BookingDtos.StandingRequest;
import com.asor.dto.EventDtos.SeatUpdate;
import com.asor.dto.PageResponse;
import com.asor.exception.ApiException;
import com.asor.repository.BookingRepository;
import com.asor.repository.EventRepository;
import com.asor.repository.SeatRepository;
import com.asor.repository.TicketCategoryRepository;
import com.asor.repository.UserRepository;
import com.asor.security.AuthPrincipal;

import lombok.RequiredArgsConstructor;

/**
 * Booking flow: create (hold tickets) -> pay (confirm) | cancel | expire.
 *
 * <h3>How double booking / overselling is prevented</h3>
 * Every state change runs in one DB transaction that takes row locks in a fixed global order:
 * <pre>
 *   event  ->  ticket categories (id order)  ->  seats (id order)
 *   booking (when it already exists) comes before categories and seats
 * </pre>
 * <ul>
 *   <li><b>Seats</b>: {@code SELECT ... FOR UPDATE} on the requested seats, then the status is checked.
 *       The second of two competing transactions waits for the first to commit, then sees HELD and gets 409.</li>
 *   <li><b>Standing tickets</b>: the category row is locked and {@code reservedCount + qty <= capacity} is checked.</li>
 *   <li><b>Fixed lock order</b> means two transactions can never wait on each other (no deadlocks).</li>
 *   <li><b>Holds expire</b>: unpaid bookings release their tickets after {@code asor.booking.hold-minutes}.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class BookingService {

    private static final int MAX_PENDING_PER_USER = 3;
    private static final String REF_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final BookingRepository bookingRepository;
    private final EventRepository eventRepository;
    private final SeatRepository seatRepository;
    private final TicketCategoryRepository categoryRepository;
    private final UserRepository userRepository;
    private final AppProperties props;
    private final Clock clock;
    private final SeatUpdateBroadcaster broadcaster;
    private final BookingMapper mapper;


    @Transactional
    public BookingResponse create(AuthPrincipal principal, CreateBookingRequest req) {
        Instant now = clock.instant();

        // Shared lock on the event: bookings run in parallel, but an event cancellation must wait for them.
        Event event = eventRepository.findByIdForShare(req.eventId())
                .orElseThrow(() -> ApiException.notFound("Event not found"));
        if (event.getStatus() != EventStatus.PUBLISHED || !event.getStartTime().isAfter(now)) {
            throw ApiException.conflict("Booking is closed for this event");
        }

        List<Long> seatIds = req.seatIds() == null ? List.of()
                : req.seatIds().stream().distinct().sorted().toList();
        Map<Long, Integer> standing = new TreeMap<>();
        if (req.standing() != null) {
            for (StandingRequest s : req.standing()) {
                standing.merge(s.categoryId(), s.quantity(), Integer::sum);
            }
        }
        int totalTickets = seatIds.size() + standing.values().stream().mapToInt(Integer::intValue).sum();
        if (totalTickets == 0) {
            throw ApiException.badRequest("Select at least one ticket");
        }
        int max = props.booking().maxTicketsPerBooking();
        if (totalTickets > max) {
            throw ApiException.badRequest("You can book at most " + max + " tickets at a time");
        }
        if (bookingRepository.countByUserIdAndStatus(principal.id(), BookingStatus.PENDING) >= MAX_PENDING_PER_USER) {
            throw ApiException.conflict("You have unpaid bookings. Please pay or cancel them first.");
        }

        Booking booking = new Booking();
        booking.setReference(newReference());
        booking.setUser(userRepository.getReferenceById(principal.id()));
        booking.setEvent(event);
        booking.setStatus(BookingStatus.PENDING);
        booking.setExpiresAt(now.plus(Duration.ofMinutes(props.booking().holdMinutes())));
        // Persist first so seats never reference a transient booking if Hibernate auto-flushes mid-way.
        // Everything below is still one transaction: any conflict rolls the whole booking back.
        bookingRepository.save(booking);

        BigDecimal total = BigDecimal.ZERO;

        // 1) standing tickets: lock categories (id order) and check the counter
        if (!standing.isEmpty()) {
            List<TicketCategory> categories = categoryRepository.lockAllByIdIn(standing.keySet());
            if (categories.size() != standing.size()) {
                throw ApiException.notFound("Ticket category not found");
            }
            for (TicketCategory c : categories) {
                if (!c.getEvent().getId().equals(event.getId()) || c.getType() != TicketType.STANDING) {
                    throw ApiException.badRequest("Invalid standing category: " + c.getId());
                }
                int qty = standing.get(c.getId());
                if (c.getCapacity() - c.getReservedCount() < qty) {
                    throw ApiException.conflict("Not enough tickets left in \"" + c.getName() + "\"");
                }
                c.setReservedCount(c.getReservedCount() + qty);
                for (int i = 0; i < qty; i++) {
                    booking.addItem(newItem(c, null));
                    total = total.add(c.getPrice());
                }
            }
        }

        // 2) seats: lock (id order), then check status under the lock
        List<Seat> seats = List.of();
        if (!seatIds.isEmpty()) {
            seats = seatRepository.lockAllByIdIn(seatIds);
            if (seats.size() != seatIds.size()) {
                throw ApiException.notFound("One or more seats do not exist");
            }
            List<String> taken = new ArrayList<>();
            for (Seat s : seats) {
                if (!s.getEvent().getId().equals(event.getId())) {
                    throw ApiException.badRequest("Seat " + s.label() + " does not belong to this event");
                }
                if (s.getStatus() != SeatStatus.AVAILABLE) {
                    taken.add(s.label());
                }
            }
            if (!taken.isEmpty()) {
                throw ApiException.conflict("These seats are no longer available: " + String.join(", ", taken));
            }
            for (Seat s : seats) {
                booking.addItem(newItem(s.getCategory(), s));
                total = total.add(s.getCategory().getPrice());
                s.setStatus(SeatStatus.HELD);
                s.setBooking(booking);
            }
        }

        booking.setTotalAmount(total);
        publishAfterCommit(event.getId(), seatIds, SeatStatus.HELD);
        return mapper.toResponse(booking);
    }

    // ------------------------------------------------------------------ pay

    /**
     * Confirms a pending booking. The payment gateway is simulated; swap this block for a real
     * gateway call/webhook. Idempotent: paying an already confirmed booking returns it unchanged.
     */
    @Transactional
    public BookingResponse pay(AuthPrincipal principal, Long bookingId, PayRequest req) {
        Booking booking = loadOwnedForUpdate(principal, bookingId, false);
        if (booking.getStatus() == BookingStatus.CONFIRMED) {
            return mapper.toResponse(booking);
        }
        if (booking.getStatus() != BookingStatus.PENDING) {
            throw ApiException.conflict("This booking is " + booking.getStatus().name().toLowerCase());
        }
        Instant now = clock.instant();
        if (!booking.getExpiresAt().isAfter(now)) {
            throw ApiException.conflict("Your ticket hold expired. Please select your tickets again.");
        }

        List<Long> seatIds = seatIdsOf(booking);
        if (!seatIds.isEmpty()) {
            for (Seat s : seatRepository.lockAllByIdIn(seatIds)) {
                if (s.getBooking() == null || !s.getBooking().getId().equals(booking.getId())) {
                    throw ApiException.conflict("Seat " + s.label() + " is no longer held for this booking");
                }
                s.setStatus(SeatStatus.BOOKED);
            }
        }

        Payment payment = new Payment();
        payment.setBooking(booking);
        payment.setMethod(req.method());
        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setAmount(booking.getTotalAmount());
        payment.setTransactionRef("TXN-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase());
        booking.setPayment(payment);
        booking.setStatus(BookingStatus.CONFIRMED);
        booking.setConfirmedAt(now);

        publishAfterCommit(booking.getEvent().getId(), seatIds, SeatStatus.BOOKED);
        return mapper.toResponse(booking);
    }

    // ------------------------------------------------------------------ cancel

    /** Customer (or admin) cancels. Confirmed bookings can be cancelled until the configured cut-off. */
    @Transactional
    public BookingResponse cancel(AuthPrincipal principal, Long bookingId) {
        Booking booking = loadOwnedForUpdate(principal, bookingId, true);
        Instant now = clock.instant();
        switch (booking.getStatus()) {
            case PENDING -> { /* free to cancel */ }
            case CONFIRMED -> {
                Instant cutoff = booking.getEvent().getStartTime()
                        .minus(Duration.ofHours(props.booking().cancellationCutoffHours()));
                if (!now.isBefore(cutoff)) {
                    throw ApiException.conflict("Bookings can only be cancelled up to "
                            + props.booking().cancellationCutoffHours() + " hours before the event");
                }
            }
            default -> throw ApiException.conflict("This booking is already " + booking.getStatus().name().toLowerCase());
        }
        finishCancellation(booking, now);
        return mapper.toResponse(booking);
    }

    /** Used when an organizer cancels the whole event: no cut-off, everything is released and refunded. */
    @Transactional
    public void cancelBySystem(Long bookingId) {
        Booking booking = bookingRepository.findByIdForUpdate(bookingId).orElse(null);
        if (booking == null) {
            return;
        }
        if (booking.getStatus() == BookingStatus.PENDING || booking.getStatus() == BookingStatus.CONFIRMED) {
            finishCancellation(booking, clock.instant());
        }
    }

    private void finishCancellation(Booking booking, Instant now) {
        boolean wasConfirmed = booking.getStatus() == BookingStatus.CONFIRMED;
        List<Long> released = releaseInventory(booking);
        if (wasConfirmed && booking.getPayment() != null) {
            booking.getPayment().setStatus(PaymentStatus.REFUNDED); // real gateway: trigger the refund here
        }
        booking.setStatus(BookingStatus.CANCELLED);
        booking.setCancelledAt(now);
        publishAfterCommit(booking.getEvent().getId(), released, SeatStatus.AVAILABLE);
    }

    // ------------------------------------------------------------------ expire

    /** Called by {@link BookingExpiryJob}. Safe to run on several instances: the row lock + status check win. */
    @Transactional
    public void expire(Long bookingId) {
        Booking booking = bookingRepository.findByIdForUpdate(bookingId).orElse(null);
        Instant now = clock.instant();
        if (booking == null || booking.getStatus() != BookingStatus.PENDING || booking.getExpiresAt().isAfter(now)) {
            return; // paid, cancelled or already handled by someone else
        }
        List<Long> released = releaseInventory(booking);
        booking.setStatus(BookingStatus.EXPIRED);
        publishAfterCommit(booking.getEvent().getId(), released, SeatStatus.AVAILABLE);
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public PageResponse<BookingResponse> myBookings(AuthPrincipal principal, int page, int size) {
        Page<Booking> result = bookingRepository.findByUserId(principal.id(),
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 50), Sort.by("createdAt").descending()));
        return PageResponse.of(result, mapper::toResponse);
    }

    @Transactional(readOnly = true)
    public BookingResponse get(AuthPrincipal principal, Long bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .filter(b -> principal.isAdmin() || b.getUser().getId().equals(principal.id()))
                .orElseThrow(() -> ApiException.notFound("Booking not found"));
        return mapper.toResponse(booking);
    }

    // ------------------------------------------------------------------ helpers

    private Booking loadOwnedForUpdate(AuthPrincipal principal, Long bookingId, boolean allowAdmin) {
        Booking booking = bookingRepository.findByIdForUpdate(bookingId)
                .orElseThrow(() -> ApiException.notFound("Booking not found"));
        boolean owner = booking.getUser().getId().equals(principal.id());
        if (!owner && !(allowAdmin && principal.isAdmin())) {
            throw ApiException.notFound("Booking not found"); // do not reveal other users' bookings
        }
        return booking;
    }

    /**
     * Gives the tickets of a booking back to the pool. Locks categories then seats in id order
     * (same order as {@link #create}) so releasing can never deadlock with a concurrent booking.
     *
     * @return ids of the seats that were released
     */
    private List<Long> releaseInventory(Booking booking) {
        Map<Long, Integer> standing = new TreeMap<>();
        List<Long> seatIds = new ArrayList<>();
        for (BookingItem item : booking.getItems()) {
            if (item.getSeat() != null) {
                seatIds.add(item.getSeat().getId());
            } else {
                standing.merge(item.getCategory().getId(), 1, Integer::sum);
            }
        }
        if (!standing.isEmpty()) {
            for (TicketCategory c : categoryRepository.lockAllByIdIn(standing.keySet())) {
                c.setReservedCount(Math.max(0, c.getReservedCount() - standing.get(c.getId())));
            }
        }
        if (!seatIds.isEmpty()) {
            for (Seat s : seatRepository.lockAllByIdIn(seatIds)) {
                // only free seats that still belong to this booking
                if (s.getBooking() != null && s.getBooking().getId().equals(booking.getId())) {
                    s.setStatus(SeatStatus.AVAILABLE);
                    s.setBooking(null);
                }
            }
        }
        return seatIds;
    }

    private static List<Long> seatIdsOf(Booking booking) {
        return booking.getItems().stream()
                .filter(i -> i.getSeat() != null)
                .map(i -> i.getSeat().getId())
                .sorted()
                .toList();
    }

    private static BookingItem newItem(TicketCategory category, Seat seat) {
        BookingItem item = new BookingItem();
        item.setCategory(category);
        item.setSeat(seat);
        item.setPrice(category.getPrice());
        item.setTicketCode("TKT-" + UUID.randomUUID().toString().replace("-", "").substring(0, 20).toUpperCase());
        return item;
    }

    private String newReference() {
        String ref;
        do {
            StringBuilder sb = new StringBuilder("ASR-");
            for (int i = 0; i < 8; i++) {
                sb.append(REF_CHARS.charAt(RANDOM.nextInt(REF_CHARS.length())));
            }
            ref = sb.toString();
        } while (bookingRepository.existsByReference(ref));
        return ref;
    }

    /** Pushes the change to connected browsers only after the DB commit, so clients never see rolled-back state. */
    private void publishAfterCommit(Long eventId, Collection<Long> seatIds, SeatStatus status) {
        SeatUpdate update = new SeatUpdate(eventId, List.copyOf(seatIds), status);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    broadcaster.publish(update);
                }
            });
        } else {
            broadcaster.publish(update);
        }
    }
}
