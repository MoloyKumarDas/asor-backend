package com.asor.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.asor.domain.BookingStatus;
import com.asor.domain.PaymentMethod;
import com.asor.domain.PaymentStatus;
import com.asor.domain.TicketType;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public final class BookingDtos {

    private BookingDtos() {
    }

    public record StandingRequest(@NotNull Long categoryId, @Min(1) @Max(50) int quantity) {
    }

    /** Seated tickets are chosen by seat id, standing tickets by category + quantity. Both may be mixed. */
    public record CreateBookingRequest(
            @NotNull Long eventId,
            List<@NotNull Long> seatIds,
            @Valid List<StandingRequest> standing) {
    }

    public record PayRequest(@NotNull PaymentMethod method) {
    }

    public record BookingItemResponse(Long id, String ticketCode, String categoryName, TicketType type,
                                      String rowLabel, Integer seatNumber, BigDecimal price) {
    }

    public record PaymentResponse(PaymentMethod method, PaymentStatus status, String transactionRef,
                                  BigDecimal amount, Instant paidAt) {
    }

    public record BookingEventInfo(Long id, String title, Instant startTime, String venueName, String city,
                                   String imageUrl) {
    }

    public record BookingResponse(
            Long id, String reference, BookingStatus status, BigDecimal totalAmount,
            Instant expiresAt, Instant createdAt, Instant confirmedAt,
            String customerName, String customerEmail,
            BookingEventInfo event, List<BookingItemResponse> items, PaymentResponse payment) {
    }
}
