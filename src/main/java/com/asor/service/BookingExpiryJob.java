package com.asor.service;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.asor.domain.BookingStatus;
import com.asor.repository.BookingRepository;

import lombok.RequiredArgsConstructor;

/** Releases tickets of unpaid bookings once their hold time is over. */
@Component
@RequiredArgsConstructor
public class BookingExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(BookingExpiryJob.class);

    private final BookingRepository bookingRepository;
    private final BookingService bookingService;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${asor.booking.expiry-check-ms:30000}")
    public void releaseExpiredHolds() {
        for (Long id : bookingRepository.findExpiredIds(BookingStatus.PENDING, clock.instant())) {
            try {
                bookingService.expire(id); // own transaction per booking
            } catch (Exception e) {
                log.warn("Could not expire booking {}: {}", id, e.getMessage());
            }
        }
    }
}
