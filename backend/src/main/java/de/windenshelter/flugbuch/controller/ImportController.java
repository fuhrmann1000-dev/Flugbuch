package de.windenshelter.flugbuch.controller;

import de.windenshelter.flugbuch.service.FlightLogFtpImportScheduler;
import de.windenshelter.flugbuch.service.FtpDownloadException;
import de.windenshelter.flugbuch.service.FtpImportRunResult;

import java.io.IOException;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import de.windenshelter.flugbuch.dto.ImportResultDto;
import de.windenshelter.flugbuch.model.StagingMainFlightLog;
import de.windenshelter.flugbuch.service.MainFlightLogImportService;
import de.windenshelter.flugbuch.service.SchleppkladdeImportService;
import de.windenshelter.flugbuch.service.SchleppbetriebImportException;
import de.windenshelter.flugbuch.service.support.ChunkedDeduplicatingSaver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Manual CSV upload for the main flight log, replacing the legacy
 * "daten_importieren.php" page. Any logged-in pilot can use it (see
 * {@code SecurityConfig}'s default {@code anyRequest().authenticated()} -
 * no extra rule needed here); it feeds the same staging table as the
 * existing nightly FTP import (ticket #29, see
 * {@code FlightLogFtpImportScheduler}), so re-uploading an already-imported
 * file is harmless - duplicates are silently skipped, not double-stored.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/imports")
@RequiredArgsConstructor
public class ImportController {

    private final MainFlightLogImportService mainFlightLogImportService;
    private final FlightLogFtpImportScheduler flightLogFtpImportScheduler;
    private final SchleppkladdeImportService schleppkladdeImportService;

    /**
     * Starts the Schleppkladde FTP import by hand (ticket #69), e.g. after an
     * outage at the upstream server. ADMIN only, see SecurityConfig.
     */
    @PostMapping("/ftp")
    public FtpImportRunResult runFtpImport() {
        try {
            return flightLogFtpImportScheduler.runNow();
        } catch (FtpDownloadException e) {
            log.warn("Manual FTP import failed: {}", e.getMessage(), e);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, e.getMessage());
        }
    }

    /**
     * Parses and stores the uploaded CSV. There is no global exception
     * handler in this app, so malformed-file errors are caught here and
     * turned into a 400 with a message the frontend can show directly,
     * rather than surfacing as an opaque 500.
     */
    @PostMapping("/main-flight-log")
    public ImportResultDto importMainFlightLog(@RequestParam("file") MultipartFile file) {
        if (file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No file was uploaded");
        }

        try {
            List<StagingMainFlightLog> entries = mainFlightLogImportService.importFromStream(file.getInputStream());
            ChunkedDeduplicatingSaver.Result result = mainFlightLogImportService.importIdempotent(entries);
            return ImportResultDto.builder()
                    .imported(result.stored())
                    .skipped(result.skipped())
                    .build();
        } catch (SchleppbetriebImportException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The uploaded file could not be read");
        }
    }

    /**
     * Imports the Schleppkladde export with all winch launches (ticket #81).
     * ADMIN only, see SecurityConfig. Uploading the same file again skips
     * every launch that is already stored.
     */
    @PostMapping("/schleppkladde")
    public ImportResultDto importSchleppkladde(@RequestParam("file") MultipartFile file) {
        if (file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No file was uploaded");
        }
        try {
            return schleppkladdeImportService.importFile(file.getInputStream());
        } catch (SchleppbetriebImportException e) {
            log.warn("Schleppkladde import rejected: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The uploaded file could not be read");
        }
    }
}
