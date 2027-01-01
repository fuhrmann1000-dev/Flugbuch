package de.windenshelter.flugbuch.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * The Schleppkladde data of a club winch launch on the printout (ticket #88),
 * display-ready like {@link PrintableFlightRow}: every field is text, "-"
 * when empty; the numbers are "Nr. 433" or empty.
 */
@Getter
@AllArgsConstructor
public class PrintableWinchLaunch {

    private final String id;
    private final String startTime;
    private final String pilotNumber;
    private final String profile;
    private final String profileId;
    private final String launchType;
    private final String winch;
    private final String winchDriver;
    private final String winchDriverNumber;
    private final String launchDirector;
    private final String launchDirectorNumber;
    private final String extra;
}
