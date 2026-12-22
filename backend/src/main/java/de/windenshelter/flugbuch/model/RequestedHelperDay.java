package de.windenshelter.flugbuch.model;

import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** A day a visitor asked for at one event, held on the confirmation token until confirmed. */
@Embeddable
@Getter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class RequestedHelperDay {

    @Column(name = "event_id", nullable = false)
    private Long eventId;

    @Column(name = "requested_date", nullable = false)
    private LocalDate day;
}
