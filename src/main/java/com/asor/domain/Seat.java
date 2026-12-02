package com.asor.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One physical seat of one event. Double booking is prevented by:
 * <ol>
 *   <li>row-level pessimistic locks (SELECT ... FOR UPDATE) while a booking is created,</li>
 *   <li>the status check done under that lock, and</li>
 *   <li>{@code @Version} as a last line of defence against any code path that forgets the lock.</li>
 * </ol>
 */
@Entity
@Table(name = "seats",
        uniqueConstraints = @UniqueConstraint(name = "uk_seat_position",
                columnNames = {"category_id", "row_index", "seat_number"}),
        indexes = @Index(name = "idx_seat_event_status", columnList = "event_id,status"))
@Getter
@Setter
@NoArgsConstructor
public class Seat {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "seat_seq")
    @SequenceGenerator(name = "seat_seq", sequenceName = "seat_seq", allocationSize = 50)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id")
    private Event event;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id")
    private TicketCategory category;

    /** 0-based, used for ordering (labels like "AA" do not sort correctly as text). */
    @Column(nullable = false)
    private int rowIndex;

    @Column(nullable = false, length = 4)
    private String rowLabel;

    @Column(nullable = false)
    private int seatNumber;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private SeatStatus status = SeatStatus.AVAILABLE;

    /** The booking that currently holds or owns this seat (null when AVAILABLE). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id")
    private Booking booking;

    @Version
    private long version;

    public String label() {
        return rowLabel + seatNumber;
    }
}
