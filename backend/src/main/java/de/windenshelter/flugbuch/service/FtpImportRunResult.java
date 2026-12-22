package de.windenshelter.flugbuch.service;

import java.util.List;

/**
 * Outcome of one FTP import run.
 *
 * @param files    reports downloaded because they were new or changed
 * @param stored   flights newly stored
 * @param skipped  flights already known (idempotent re-import)
 * @param failures one human-readable line per file that could not be imported
 */
public record FtpImportRunResult(int files, int stored, int skipped, List<String> failures) {

    public boolean failed() {
        return !failures.isEmpty();
    }
}
