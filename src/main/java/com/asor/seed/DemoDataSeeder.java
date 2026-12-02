package com.asor.seed;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.asor.domain.EventCategory;
import com.asor.domain.Role;
import com.asor.domain.TicketType;
import com.asor.domain.User;
import com.asor.domain.Venue;
import com.asor.dto.EventDtos.CreateEventRequest;
import com.asor.dto.EventDtos.EventDetailResponse;
import com.asor.dto.EventDtos.TicketCategoryRequest;
import com.asor.repository.UserRepository;
import com.asor.repository.VenueRepository;
import com.asor.security.AuthPrincipal;
import com.asor.service.EventManagementService;

import lombok.RequiredArgsConstructor;

/**
 * Inserts demo accounts, venues and events on the first start with an empty database so the Angular app
 * has something to show. Disable with SEED_ENABLED=false.
 * <pre>
 *   admin@asor.com      / Admin@123
 *   customer@asor.com   / Customer@123
 * </pre>
 */
@Component
@RequiredArgsConstructor
@Order(3)
@ConditionalOnProperty(name = "asor.seed.enabled", havingValue = "true")
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private final UserRepository userRepository;
    private final VenueRepository venueRepository;
    private final PasswordEncoder passwordEncoder;
    private final EventManagementService eventService;

    @Override
    public void run(ApplicationArguments args) {
        if (userRepository.count() > 0) {
            return;
        }
        User admin = createUser("ASOR Admin", "admin@asor.com", "Admin@123", Role.ADMIN);
        createUser("Demo Customer", "customer@asor.com", "Customer@123", Role.CUSTOMER);
        AuthPrincipal op = new AuthPrincipal(admin.getId(), admin.getEmail(), Role.ADMIN);

        Venue arena = venue("Dhaka Grand Arena", "Purbachal Expressway, Dhaka", "Dhaka", 5000);
        Venue hall = venue("Chattogram Shilpakala Hall", "GEC Circle, Chattogram", "Chattogram", 1200);
        Venue cultural = venue("Rajshahi Cultural Hall", "Shaheb Bazar, Rajshahi", "Rajshahi", 800);
        Venue theatre = venue("Dhaka Black Box Theatre", "Dhanmondi, Dhaka", "Dhaka", 300);

        publish(op, "Sunset Sessions Live", "An open-air night of live bands, big sound and bigger crowds.",
                EventCategory.MUSIC_CONCERT, arena, 5, List.of(
                        seated("VIP", 3500, 5, 10),
                        seated("Gold", 2000, 10, 20),
                        standing("General Admission", 800, 500)));
        publish(op, "Laugh Out Loud: Stand-up Night", "Five comedians, one stage, zero filter.",
                EventCategory.STAND_UP_COMEDY, hall, 2, List.of(
                        seated("Front Row", 1500, 3, 10),
                        seated("Standard", 700, 15, 20)));
        publish(op, "Folk & Fusion Cultural Night", "Baul, folk and fusion performances from across Bengal.",
                EventCategory.CULTURAL_PROGRAM, cultural, 12, List.of(
                        seated("Reserved", 500, 10, 20),
                        standing("Open Ground", 250, 200)));
        publish(op, "Midnight Theatre Special", "A one-night-only immersive stage performance.",
                EventCategory.SPECIAL_PERFORMANCE, theatre, 20, List.of(
                        seated("Orchestra", 1200, 8, 12)));
        log.info("Demo data created. Logins: admin@asor.com / customer@asor.com");
    }

    private User createUser(String name, String email, String password, Role role) {
        User u = new User();
        u.setName(name);
        u.setEmail(email);
        u.setPasswordHash(passwordEncoder.encode(password));
        u.setRole(role);
        return userRepository.save(u);
    }

    private Venue venue(String name, String address, String city, int capacity) {
        Venue v = new Venue();
        v.setName(name);
        v.setAddress(address);
        v.setCity(city);
        v.setCapacity(capacity);
        return venueRepository.save(v);
    }

    private void publish(AuthPrincipal op, String title, String description, EventCategory category, Venue venue,
                         int daysFromNow, List<TicketCategoryRequest> categories) {
        Instant start = Instant.now().plus(daysFromNow, ChronoUnit.DAYS).truncatedTo(ChronoUnit.HOURS);
        EventDetailResponse created = eventService.create(op, new CreateEventRequest(
                title, description, category, venue.getId(), start, start.plus(3, ChronoUnit.HOURS), null, categories));
        eventService.publish(op, created.id());
    }

    private static TicketCategoryRequest seated(String name, int price, int rows, int seatsPerRow) {
        return new TicketCategoryRequest(name, TicketType.SEATED, BigDecimal.valueOf(price), rows, seatsPerRow, null);
    }

    private static TicketCategoryRequest standing(String name, int price, int capacity) {
        return new TicketCategoryRequest(name, TicketType.STANDING, BigDecimal.valueOf(price), null, null, capacity);
    }
}
