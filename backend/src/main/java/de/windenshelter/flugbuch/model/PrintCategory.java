package de.windenshelter.flugbuch.model;

import de.windenshelter.flugbuch.dto.FlightLogEntryDto;

/**
 * The two daily printouts for the Flugvorbereitungsraum (ticket #68). A flight
 * with a registration is a UL flight (motorised, incl. UL tows); everything
 * without one is a hang glider or paraglider flight.
 */
public enum PrintCategory {

    UL("ul", "Flugbuch UL", "flight-log-ul"),
    HG_GS("hg-gs", "Flugbuch Drachen/Gleitschirm", "flight-log-hg-gs");

    private final String fileSuffix;
    private final String title;
    private final String template;

    PrintCategory(String fileSuffix, String title, String template) {
        this.fileSuffix = fileSuffix;
        this.title = title;
        this.template = template;
    }

    /** Thymeleaf template of this group's printout: each has its own layout. */
    public String template() {
        return template;
    }

    public String fileSuffix() {
        return fileSuffix;
    }

    public String title() {
        return title;
    }

    public static PrintCategory of(FlightLogEntryDto flight) {
        String registration = flight.getRegistration();
        return registration != null && !registration.isBlank() ? UL : HG_GS;
    }
}
