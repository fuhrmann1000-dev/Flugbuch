package de.windenshelter.flugbuch.dto;

import java.time.Instant;

/** Daily printout settings for the admin (ticket #68). The token itself is never part of it. */
public record PrintSettingsDto(boolean enabled, String failureMailTo, boolean tokenSet, Instant lastSeenAt) {
}
