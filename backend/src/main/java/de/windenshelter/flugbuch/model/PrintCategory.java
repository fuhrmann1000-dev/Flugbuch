package de.windenshelter.flugbuch.model;

import de.windenshelter.flugbuch.dto.FlightLogEntryDto;

/**
 * The two daily printouts for the Flugvorbereitungsraum (ticket #68). A flight
 * with a registration is a UL flight (motorised, incl. UL tows); everything
 * without one is a hang glider or paraglider flight.
 */
public enum PrintCategory {

    UL("ul", "Flugbuch UL"),
    HG_GS("hg-gs", "Flugbuch Drachen/Gleitschirm");

    private final String fileSuffix;
    private final String title;

    PrintCategory(String fileSuffix, String title) {
        this.fileSuffix = fileSuffix;
        this.title = title;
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
