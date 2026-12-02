package com.asor.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.asor.dto.AuthDtos.AdminCreateRequest;
import com.asor.dto.AuthDtos.UserResponse;
import com.asor.dto.BookingDtos.BookingResponse;
import com.asor.dto.EventDtos.CreateEventRequest;
import com.asor.dto.EventDtos.EventDetailResponse;
import com.asor.dto.EventDtos.EventStatsResponse;
import com.asor.dto.EventDtos.EventSummaryResponse;
import com.asor.dto.EventDtos.TicketCategoryRequest;
import com.asor.dto.EventDtos.UpdateEventRequest;
import com.asor.dto.EventDtos.VenueRequest;
import com.asor.dto.EventDtos.VenueResponse;
import com.asor.dto.PageResponse;
import com.asor.security.AuthPrincipal;
import com.asor.service.AuthService;
import com.asor.service.EventManagementService;
import com.asor.service.VenueService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * Admin panel API. SecurityConfig restricts everything under /api/admin/** to ROLE_ADMIN,
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

    private final EventManagementService events;
    private final VenueService venues;
    private final AuthService authService;

    // ---- admins

    /** An existing admin creates another admin account. */
    @PostMapping("/admins")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse createAdmin(@Valid @RequestBody AdminCreateRequest request) {
        return authService.createAdmin(request);
    }


    @PostMapping("/venues")
    @ResponseStatus(HttpStatus.CREATED)
    public VenueResponse createVenue(@Valid @RequestBody VenueRequest request) {
        return venues.create(request);
    }


    @GetMapping("/events")
    public PageResponse<EventSummaryResponse> myEvents(@AuthenticationPrincipal AuthPrincipal principal,
                                                       @RequestParam(defaultValue = "0") int page,
                                                       @RequestParam(defaultValue = "10") int size) {
        return events.myEvents(principal, page, size);
    }

    @PostMapping("/events")
    @ResponseStatus(HttpStatus.CREATED)
    public EventDetailResponse create(@AuthenticationPrincipal AuthPrincipal principal,
                                      @Valid @RequestBody CreateEventRequest request) {
        return events.create(principal, request);
    }

    @GetMapping("/events/{id}")
    public EventDetailResponse detail(@AuthenticationPrincipal AuthPrincipal principal, @PathVariable Long id) {
        return events.manageDetail(principal, id);
    }

    /**
     * Edit title, description, category, date/time, venue and picture URL. Works for drafts and for
     * published events
     */
    @PutMapping("/events/{id}")
    public EventDetailResponse update(@AuthenticationPrincipal AuthPrincipal principal, @PathVariable Long id,
                                      @Valid @RequestBody UpdateEventRequest request) {
        return events.update(principal, id, request);
    }

    /** multipart/form-data with a part named "file" (JPEG/PNG/WebP, max 5 MB). */
    @PostMapping(value = "/events/{id}/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public EventDetailResponse uploadImage(@AuthenticationPrincipal AuthPrincipal principal, @PathVariable Long id,
                                           @RequestPart("file") MultipartFile file) {
        return events.attachImage(principal, id, file);
    }

    @PostMapping("/events/{id}/publish")
    public EventDetailResponse publish(@AuthenticationPrincipal AuthPrincipal principal, @PathVariable Long id) {
        return events.publish(principal, id);
    }

    @PostMapping("/events/{id}/cancel")
    public EventDetailResponse cancel(@AuthenticationPrincipal AuthPrincipal principal, @PathVariable Long id) {
        return events.cancel(principal, id);
    }

    // ---- ticket categories (draft events only)

    @PostMapping("/events/{id}/categories")
    @ResponseStatus(HttpStatus.CREATED)
    public EventDetailResponse addCategory(@AuthenticationPrincipal AuthPrincipal principal, @PathVariable Long id,
                                           @Valid @RequestBody TicketCategoryRequest request) {
        return events.addCategory(principal, id, request);
    }

    @DeleteMapping("/events/{id}/categories/{categoryId}")
    public EventDetailResponse removeCategory(@AuthenticationPrincipal AuthPrincipal principal,
                                              @PathVariable Long id, @PathVariable Long categoryId) {
        return events.removeCategory(principal, id, categoryId);
    }

    // ---- sales

    @GetMapping("/events/{id}/bookings")
    public PageResponse<BookingResponse> bookings(@AuthenticationPrincipal AuthPrincipal principal,
                                                  @PathVariable Long id,
                                                  @RequestParam(defaultValue = "0") int page,
                                                  @RequestParam(defaultValue = "20") int size) {
        return events.bookings(principal, id, page, size);
    }

    @GetMapping("/events/{id}/stats")
    public EventStatsResponse stats(@AuthenticationPrincipal AuthPrincipal principal, @PathVariable Long id) {
        return events.stats(principal, id);
    }
}
