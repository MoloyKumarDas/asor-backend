package com.asor.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.asor.domain.EventCategory;
import com.asor.domain.EventStatus;
import com.asor.domain.SeatStatus;
import com.asor.domain.TicketType;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class EventDtos {

    private EventDtos() {
    }

    public record VenueRequest(
            @NotBlank @Size(max = 150) String name,
            @NotBlank @Size(max = 255) String address,
            @NotBlank @Size(max = 80) String city,
            @NotNull @Min(1) @Max(200000) Integer capacity,
            @Size(max = 2000) String description) {
    }

    public record VenueResponse(Long id, String name, String address, String city, int capacity, String description) {
    }

    // ---------- ticket categories ----------

    /**
     * SEATED  -> rows + seatsPerRow are required (seats are generated automatically).
     * STANDING -> capacity is required.
     */
    public record TicketCategoryRequest(
            @NotBlank @Size(max = 80) String name,
            @NotNull TicketType type,
            @NotNull @DecimalMin("0.00") @Digits(integer = 8, fraction = 2) BigDecimal price,
            @Min(1) @Max(100) Integer rows,
            @Min(1) @Max(100) Integer seatsPerRow,
            @Min(1) @Max(100000) Integer capacity) {
    }

    public record TicketCategoryResponse(Long id, String name, TicketType type, BigDecimal price,
                                         int capacity, int available, Integer rows, Integer seatsPerRow) {
    }

    // ---------- events ----------

    public record CreateEventRequest(
            @NotBlank @Size(max = 150) String title,
            @Size(max = 5000) String description,
            @NotNull EventCategory category,
            @NotNull Long venueId,
            @NotNull Instant startTime,
            @NotNull Instant endTime,
            @Size(max = 500) String imageUrl,
            @NotEmpty @Valid List<TicketCategoryRequest> categories) {
    }

    public record UpdateEventRequest(
            @NotBlank @Size(max = 150) String title,
            @Size(max = 5000) String description,
            @NotNull EventCategory category,
            @NotNull Long venueId,
            @NotNull Instant startTime,
            @NotNull Instant endTime,
            @Size(max = 500) String imageUrl) {
    }

    /** Card shown on the home page / event list. */
    public record EventSummaryResponse(
            Long id, String title, EventCategory category, EventStatus status, String imageUrl,
            Instant startTime, Instant endTime, String venueName, String city,
            BigDecimal minPrice, int availableTickets, boolean soldOut) {
    }

    /** Everything shown after clicking an event picture. */
    public record EventDetailResponse(
            Long id, String title, String description, EventCategory category, EventStatus status,
            String imageUrl, Instant startTime, Instant endTime, VenueResponse venue, String organizerName,
            boolean bookable, boolean soldOut, List<TicketCategoryResponse> categories) {
    }

    // ---------- real-time availability ----------

    public record CategoryAvailability(Long categoryId, int capacity, int available) {
    }

    public record AvailabilityResponse(Long eventId, List<CategoryAvailability> categories) {
    }

    public record SeatResponse(Long id, Long categoryId, String rowLabel, int rowIndex, int seatNumber,
                               SeatStatus status) {
    }

    /** Pushed over SSE whenever seats change state. Clients may patch the seat map or simply refetch. */
    public record SeatUpdate(Long eventId, List<Long> seatIds, SeatStatus status) {
    }

    // ---------- organizer dashboard ----------

    public record EventStatsResponse(Long eventId, long confirmedBookings, long pendingBookings,
                                     long ticketsSold, BigDecimal revenue) {
    }
}
