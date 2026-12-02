package com.asor.service;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.asor.domain.Event;
import com.asor.domain.SeatStatus;
import com.asor.domain.TicketCategory;
import com.asor.domain.TicketType;
import com.asor.repository.SeatCount;
import com.asor.repository.SeatRepository;

import lombok.RequiredArgsConstructor;

/** Computes "how many tickets are left" per category, for one event or many events at once. */
@Service
@RequiredArgsConstructor
public class AvailabilityService {

    private final SeatRepository seatRepository;

    /** @return eventId -> (categoryId -> available tickets) */
    @Transactional(readOnly = true)
    public Map<Long, Map<Long, Integer>> forEvents(Collection<Event> events) {
        if (events.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = events.stream().map(Event::getId).toList();
        Map<Long, Long> seatedAvailable = new HashMap<>();
        for (SeatCount sc : seatRepository.countByEventsAndStatus(ids, SeatStatus.AVAILABLE)) {
            seatedAvailable.put(sc.categoryId(), sc.count());
        }
        Map<Long, Map<Long, Integer>> result = new HashMap<>();
        for (Event e : events) {
            Map<Long, Integer> perCategory = new LinkedHashMap<>();
            for (TicketCategory c : e.getCategories()) {
                int available = c.getType() == TicketType.SEATED
                        ? seatedAvailable.getOrDefault(c.getId(), 0L).intValue()
                        : Math.max(0, c.getCapacity() - c.getReservedCount());
                perCategory.put(c.getId(), available);
            }
            result.put(e.getId(), perCategory);
        }
        return result;
    }

    @Transactional(readOnly = true)
    public Map<Long, Integer> forEvent(Event event) {
        return forEvents(List.of(event)).get(event.getId());
    }
}
