package de.windenshelter.flugbuch.model;

import de.windenshelter.flugbuch.dto.FlightLogEntryDto;

/**
 * The daily printouts for the Flugvorbereitungsraum (ticket #68). A flight
 * with a registration is a UL flight (motorised, incl. UL tows); everything
 * without one is a hang glider or paraglider flight. From 2027 on all flights
 * of a day go onto one printout in time order ({@link #ALL}, ticket #85).
 */
public enum PrintCategory {

    UL("ul", "Flugbuch UL", "flight-log-ul"),
    HG_GS("hg-gs", "Flugbuch Drachen/Gleitschirm", "flight-log-hg-gs"),
    ALL("alle", "Flugbuch", "flight-log-all");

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

    /** Whether a flight belongs on this group's printout. */
    public boolean includes(FlightLogEntryDto flight) {
        return this == ALL || of(flight) == this;
    }

    /** UL or HG_GS, by the registration; never ALL. */
    public static PrintCategory of(FlightLogEntryDto flight) {
        String registration = flight.getRegistration();
        return registration != null && !registration.isBlank() ? UL : HG_GS;
    }
}
