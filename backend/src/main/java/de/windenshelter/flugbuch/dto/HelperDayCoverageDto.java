package de.windenshelter.flugbuch.dto;

import java.time.LocalDate;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** How many helpers are available on one day of an event, and with which skills. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HelperDayCoverageDto {

    private LocalDate date;
    private int helperCount;
    /** "First name (skills)" per helper, sorted by first name. */
    private List<String> helpers;
}
