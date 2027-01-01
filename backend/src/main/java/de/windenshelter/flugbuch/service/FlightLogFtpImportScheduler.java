package de.windenshelter.flugbuch.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import de.windenshelter.flugbuch.dto.ImportResultDto;
import de.windenshelter.flugbuch.configuration.ftp.FetchedFile;
import de.windenshelter.flugbuch.configuration.ftp.FtpFileFetcher;
import de.windenshelter.flugbuch.configuration.ftp.FtpProperties;
import de.windenshelter.flugbuch.configuration.ftp.FtpSettingsProvider;
import de.windenshelter.flugbuch.model.StagingMainFlightLog;
import de.windenshelter.flugbuch.service.support.ChunkedDeduplicatingSaver;
import lombok.extern.slf4j.Slf4j;

/**
 * Imports the daily reports of the Cottbus Schleppkladde (tickets #29, #69).
 *
 * Process:
 * <ol>
 *   <li>22:00 - an hour after the upstream export at 21:00 - list the FTP
 *       directory and download every report that is new or changed.</li>
 *   <li>An empty directory is normal on days without flights: logged, no error.</li>
 *   <li>Each file is imported idempotently and only then marked as processed.</li>
 *   <li>If the run fails, it is repeated at 22:30 and 23:30. After the last
 *       failed attempt the admin gets a mail.</li>
 * </ol>
 * Nothing runs unless {@code ftp.enabled} is true, so staging never fetches.
 */
@Slf4j
@Component
public class FlightLogFtpImportScheduler {

    static final int MAX_ATTEMPTS = 3;

    private final FtpFileFetcher ftpFileFetcher;
    private final MainFlightLogImportService mainFlightLogImportService;
    private final SchleppkladdeImportService schleppkladdeImportService;
    private final FtpImportFailureMailService failureMailService;
    private final FtpSettingsProvider settingsProvider;
    private final Clock clock;

    private LocalDate attemptDate;
    private int attempts;
    private boolean succeeded;

    @Autowired
    public FlightLogFtpImportScheduler(FtpFileFetcher ftpFileFetcher,
                                       MainFlightLogImportService mainFlightLogImportService,
                                       SchleppkladdeImportService schleppkladdeImportService,
                                       FtpImportFailureMailService failureMailService,
                                       FtpSettingsProvider settingsProvider) {
        this(ftpFileFetcher, mainFlightLogImportService, schleppkladdeImportService, failureMailService, settingsProvider,
                Clock.systemDefaultZone());
    }

    FlightLogFtpImportScheduler(FtpFileFetcher ftpFileFetcher,
                                MainFlightLogImportService mainFlightLogImportService,
                                SchleppkladdeImportService schleppkladdeImportService,
                                FtpImportFailureMailService failureMailService,
                                FtpSettingsProvider settingsProvider,
                                Clock clock) {
        this.ftpFileFetcher = ftpFileFetcher;
        this.mainFlightLogImportService = mainFlightLogImportService;
        this.schleppkladdeImportService = schleppkladdeImportService;
        this.failureMailService = failureMailService;
        this.settingsProvider = settingsProvider;
        this.clock = clock;
    }

    /** First attempt of the day. */
    @Scheduled(cron = "${ftp.import-cron:0 0 22 * * *}")
    public synchronized void importDailyFlightLog() {
        if (!settingsProvider.current().isEnabled()) {
            log.debug("FTP import disabled (FTP_ENABLED is not true), skipping");
            return;
        }
        attemptDate = LocalDate.now(clock);
        attempts = 0;
        succeeded = false;
        scheduledAttempt();
    }

    /** Repeats a failed run of the same day until {@link #MAX_ATTEMPTS} is reached. */
    @Scheduled(cron = "${ftp.retry-cron:0 30 22,23 * * *}")
    public synchronized void retryFailedImport() {
        if (succeeded || attempts == 0 || attempts >= MAX_ATTEMPTS || !settingsProvider.current().isEnabled()
                || !LocalDate.now(clock).equals(attemptDate)) {
            return;
        }
        scheduledAttempt();
    }

    /**
     * Manual run from the data management page. Works even when the nightly
     * schedule is disabled, but still needs the FTP access to be configured.
     *
     * @throws FtpDownloadException if the server cannot be reached or read
     */
    public synchronized FtpImportRunResult runNow() {
        FtpProperties ftpProperties = settingsProvider.current();
        if (ftpProperties.getHost() == null || ftpProperties.getHost().isBlank()) {
            throw new FtpDownloadException("FTP access is not configured (no host in the settings or FTP_HOST)");
        }
        FtpImportRunResult result = runOnce();
        log.info("Manual FTP import: {} files, {} stored, {} known, {} failed",
                result.files(), result.stored(), result.skipped(), result.failures().size());
        if (!result.failed() && LocalDate.now(clock).equals(attemptDate)) {
            succeeded = true;
        }
        return result;
    }

    private void scheduledAttempt() {
        attempts++;
        String failure;
        try {
            FtpImportRunResult result = runOnce();
            if (!result.failed()) {
                succeeded = true;
                return;
            }
            failure = String.join("\n", result.failures());
        } catch (FtpDownloadException e) {
            log.error("FTP import attempt {}/{} failed: {}", attempts, MAX_ATTEMPTS, e.getMessage(), e);
            failure = e.getMessage();
        }
        if (attempts >= MAX_ATTEMPTS) {
            failureMailService.sendFailure("Versuch " + attempts + " von " + MAX_ATTEMPTS + ":\n" + failure);
        }
    }

    private FtpImportRunResult runOnce() {
        List<FetchedFile> files = ftpFileFetcher.fetchNewFiles();
        if (files.isEmpty()) {
            log.info("FTP import: no new reports (normal on days without flights)");
            return new FtpImportRunResult(0, 0, 0, List.of());
        }

        int stored = 0;
        int skipped = 0;
        List<String> failures = new ArrayList<>();
        for (FetchedFile file : files) {
            try (InputStream csvContent = Files.newInputStream(file.localPath())) {
                int fileStored;
                int fileSkipped;
                if (SchleppkladdeImportService.isSchleppkladdeExport(file.localPath())) {
                    // Club winch launches from Cottbus in the Schleppkladde format (ticket #88).
                    ImportResultDto result = schleppkladdeImportService.importFile(csvContent);
                    fileStored = result.getImported();
                    fileSkipped = result.getSkipped();
                } else {
                    List<StagingMainFlightLog> entries = mainFlightLogImportService.importFromStream(csvContent);
                    ChunkedDeduplicatingSaver.Result result = mainFlightLogImportService.importIdempotent(entries);
                    fileStored = result.stored();
                    fileSkipped = result.skipped();
                }
                stored += fileStored;
                skipped += fileSkipped;
                ftpFileFetcher.markProcessed(file);
                log.info("FTP import of {}: {} stored, {} already known", file.remoteName(), fileStored, fileSkipped);
            } catch (IOException | RuntimeException e) {
                log.error("FTP import of {} failed: {}", file.remoteName(), e.getMessage(), e);
                failures.add(file.remoteName() + ": " + e.getMessage());
            }
        }
        return new FtpImportRunResult(files.size(), stored, skipped, failures);
    }
}
