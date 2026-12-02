package com.asor.domain;

import java.math.BigDecimal;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A price tier of an event, e.g. "VIP" (seated) or "General Admission" (standing).
 * <ul>
 *   <li>SEATED: has a grid of {@link Seat} rows; availability is the count of AVAILABLE seats.</li>
 *   <li>STANDING: no seats; {@code reservedCount} (held + sold) is the counter that is guarded
 *       by a row lock so it can never exceed {@code capacity}.</li>
 * </ul>
 */
@Entity
@Table(name = "ticket_categories")
@Getter
@Setter
@NoArgsConstructor
public class TicketCategory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id")
    private Event event;

    @Column(nullable = false, length = 80)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TicketType type;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @Column(nullable = false)
    private int capacity;

    /** Only for SEATED: number of rows. */
    private Integer rowCount;

    /** Only for SEATED: seats in each row. */
    private Integer seatsPerRow;

    /** Only used for STANDING: tickets currently held or sold. */
    @Column(nullable = false)
    private int reservedCount;
}
