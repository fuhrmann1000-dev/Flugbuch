package de.windenshelter.flugbuch.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

/** Body for saving the daily printout settings. */
public record PrintSettingsRequest(boolean enabled, @Email @Size(max = 255) String failureMailTo) {
}
