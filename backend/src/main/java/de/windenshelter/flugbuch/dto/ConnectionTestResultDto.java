package de.windenshelter.flugbuch.dto;

/** Outcome of an FTP or mail connection test: success flag and a readable message. */
public record ConnectionTestResultDto(boolean ok, String message) {
}
