package de.windenshelter.flugbuch.dto;

import java.time.LocalDate;

import de.windenshelter.flugbuch.model.HelperEventStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** A helper event as shown to helpers and organizers (ticket #66). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HelperEventDto {

    private Long id;
    private String name;
    private LocalDate firstDay;
    private LocalDate lastDay;
    private LocalDate registrationDeadline;
    private HelperEventStatus status;
    private String description;
    /** True if sign-ups and changes are accepted today. */
    private boolean registrationOpen;
}
