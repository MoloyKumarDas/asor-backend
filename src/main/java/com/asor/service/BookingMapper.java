package com.asor.service;

import java.util.List;

import org.springframework.stereotype.Component;

import com.asor.domain.Booking;
import com.asor.domain.BookingItem;
import com.asor.domain.Event;
import com.asor.domain.Payment;
import com.asor.domain.Seat;
import com.asor.dto.BookingDtos.BookingEventInfo;
import com.asor.dto.BookingDtos.BookingItemResponse;
import com.asor.dto.BookingDtos.BookingResponse;
import com.asor.dto.BookingDtos.PaymentResponse;

import lombok.RequiredArgsConstructor;

/** Entity -> DTO conversion. Call inside a transaction (lazy relations are read here). */
@Component
@RequiredArgsConstructor
public class BookingMapper {

    private final FileStorageService storage;

    public BookingResponse toResponse(Booking b) {
        Event e = b.getEvent();
        List<BookingItemResponse> items = b.getItems().stream().map(this::toItem).toList();
        Payment p = b.getPayment();
        PaymentResponse payment = p == null ? null
                : new PaymentResponse(p.getMethod(), p.getStatus(), p.getTransactionRef(), p.getAmount(),
                p.getCreatedAt());
        BookingEventInfo info = new BookingEventInfo(e.getId(), e.getTitle(), e.getStartTime(),
                e.getVenue().getName(), e.getVenue().getCity(), storage.publicUrl(e.getImageUrl()));
        return new BookingResponse(b.getId(), b.getReference(), b.getStatus(), b.getTotalAmount(),
                b.getExpiresAt(), b.getCreatedAt(), b.getConfirmedAt(),
                b.getUser().getName(), b.getUser().getEmail(), info, items, payment);
    }

    private BookingItemResponse toItem(BookingItem i) {
        Seat s = i.getSeat();
        return new BookingItemResponse(i.getId(), i.getTicketCode(), i.getCategory().getName(),
                i.getCategory().getType(), s == null ? null : s.getRowLabel(), s == null ? null : s.getSeatNumber(),
                i.getPrice());
    }
}
