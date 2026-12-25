package de.windenshelter.flugbuch.dto;

import java.time.Instant;
import java.time.LocalDate;

import de.windenshelter.flugbuch.model.PrintCategory;
import de.windenshelter.flugbuch.model.PrintJob;

/** A print job as seen by the print computer and the admin (ticket #68). */
public record PrintJobDto(Long id, LocalDate flightDate, PrintCategory category, String title, String fileName,
                          int flightCount, Instant createdAt, Instant printedAt, Instant failureMailedAt) {

    public static PrintJobDto of(PrintJob job) {
        return new PrintJobDto(job.getId(), job.getFlightDate(), job.getCategory(), job.getCategory().title(),
                job.getFileName(), job.getFlightCount(), job.getCreatedAt(), job.getPrintedAt(),
                job.getFailureMailedAt());
    }
}
