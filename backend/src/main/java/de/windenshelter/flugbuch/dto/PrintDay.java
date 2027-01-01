package de.windenshelter.flugbuch.dto;

import java.util.List;

import lombok.Getter;

/**
 * One day on a printout: its heading ("14.11.2026 - Altes Lager (EDPU)") and
 * its flights. The daily printout has one; a printout over a period has one
 * per flying day, each starting on a new page. A class with getters rather
 * than a record, for the same Thymeleaf reason as {@link PrintableFlightRow}.
 *
 * The show* flags let a layout leave out columns that are empty for the whole
 * day: winch launches of hang gliders and paragliders have no landing time,
 * no flight director and usually no height (ticket #81).
 */
@Getter
public class PrintDay {

    private final String subtitle;
    private final List<PrintableFlightRow> rows;
    private final boolean showLanding;
    private final boolean showDirector;
    private final boolean showHeight;
    private final boolean showRoute;
    /** Every flight of the day is a club winch launch: print the Schleppkladde table (ticket #88). */
    private final boolean winchOnly;

    public PrintDay(String subtitle, List<PrintableFlightRow> rows) {
        this.subtitle = subtitle;
        this.rows = rows;
        this.showLanding = rows.stream().anyMatch(r -> r.getTimeRange().contains(" - "));
        this.showDirector = rows.stream().anyMatch(r -> !"-".equals(r.getFlightDirector()));
        this.showHeight = rows.stream().anyMatch(r -> !"-".equals(r.getTowHeight()));
        this.showRoute = rows.stream().anyMatch(r -> !"- -> -".equals(r.getRoute()));
        this.winchOnly = !rows.isEmpty() && rows.stream().allMatch(r -> r.getWinch() != null);
    }
}
