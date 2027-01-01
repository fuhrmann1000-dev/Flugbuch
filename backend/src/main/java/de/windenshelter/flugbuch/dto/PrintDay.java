package de.windenshelter.flugbuch.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * One day on a printout: its heading ("14.11.2026 - Altes Lager (EDPU)") and
 * its flights. The daily printout has one; a printout over a period has one
 * per flying day, each starting on a new page. A class with getters rather
 * than a record, for the same Thymeleaf reason as {@link PrintableFlightRow}.
 */
@Getter
@AllArgsConstructor
public class PrintDay {

    private final String subtitle;
    private final List<PrintableFlightRow> rows;
}
