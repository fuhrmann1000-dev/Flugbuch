package de.windenshelter.flugbuch.model;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * An event helpers can sign up for, e.g. "Flatlands HG 2027" (ticket #66).
 * Maintained by the ORGANIZER role instead of being fixed in code.
 */
@Entity
@Table(name = "helper_events")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class HelperEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private LocalDate firstDay;

    @Column(nullable = false)
    private LocalDate lastDay;

    /** Last day sign-ups and changes are accepted; empty means until the last day of the event. */
    private LocalDate registrationDeadline;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private HelperEventStatus status = HelperEventStatus.DRAFT;

    @Column(length = 2000)
    private String description;

    /** True if helpers may sign up or change their days on {@code today}. */
    public boolean acceptsRegistrations(LocalDate today) {
        LocalDate deadline = registrationDeadline != null ? registrationDeadline : lastDay;
        return status == HelperEventStatus.OPEN && !today.isAfter(deadline);
    }

    public boolean contains(LocalDate date) {
        return !date.isBefore(firstDay) && !date.isAfter(lastDay);
    }
}
