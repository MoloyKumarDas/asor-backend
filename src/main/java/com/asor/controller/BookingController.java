package com.asor.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.asor.dto.BookingDtos.BookingResponse;
import com.asor.dto.BookingDtos.CreateBookingRequest;
import com.asor.dto.BookingDtos.PayRequest;
import com.asor.dto.PageResponse;
import com.asor.security.AuthPrincipal;
import com.asor.service.BookingService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** Customer booking flow. All endpoints require login. */
@RestController
@RequestMapping("/api/bookings")
@RequiredArgsConstructor
public class BookingController {

    private final BookingService bookingService;

    /** Step 1: pick seats / standing tickets. They are held for a few minutes (see expiresAt). */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BookingResponse create(@AuthenticationPrincipal AuthPrincipal principal,
                                  @Valid @RequestBody CreateBookingRequest request) {
        return bookingService.create(principal, request);
    }

    /** Step 2: pay before the hold expires. */
    @PostMapping("/{id}/pay")
    public BookingResponse pay(@AuthenticationPrincipal AuthPrincipal principal, @PathVariable Long id,
                               @Valid @RequestBody PayRequest request) {
        return bookingService.pay(principal, id, request);
    }

    @PostMapping("/{id}/cancel")
    public BookingResponse cancel(@AuthenticationPrincipal AuthPrincipal principal, @PathVariable Long id) {
        return bookingService.cancel(principal, id);
    }

    @GetMapping("/my")
    public PageResponse<BookingResponse> mine(@AuthenticationPrincipal AuthPrincipal principal,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "10") int size) {
        return bookingService.myBookings(principal, page, size);
    }

    @GetMapping("/{id}")
    public BookingResponse get(@AuthenticationPrincipal AuthPrincipal principal, @PathVariable Long id) {
        return bookingService.get(principal, id);
    }
}
