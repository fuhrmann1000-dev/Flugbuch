package de.windenshelter.flugbuch.dto;

import java.time.LocalDate;

import de.windenshelter.flugbuch.model.HelperEventStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** Body for creating or changing a helper event (ORGANIZER, ticket #66). */
@Data
public class HelperEventRequest {

    @NotBlank
    @Size(max = 255)
    private String name;

    @NotNull
    private LocalDate firstDay;

    @NotNull
    private LocalDate lastDay;

    private LocalDate registrationDeadline;

    @NotNull
    private HelperEventStatus status;

    @Size(max = 2000)
    private String description;
}
