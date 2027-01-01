package de.windenshelter.flugbuch.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.windenshelter.flugbuch.configuration.ftp.FetchedFile;
import de.windenshelter.flugbuch.configuration.ftp.FtpFileFetcher;
import de.windenshelter.flugbuch.configuration.ftp.FtpProperties;
import de.windenshelter.flugbuch.configuration.ftp.FtpSettingsProvider;
import de.windenshelter.flugbuch.model.StagingMainFlightLog;
import de.windenshelter.flugbuch.service.support.ChunkedDeduplicatingSaver;

/**
 * The FTP side is mocked ({@link FtpFileFetcher} is an interface), the
 * parser too, since {@code MainFlightLogImportServiceTest} covers it. This
 * test is about the process: disabled on staging, empty directory is fine,
 * retries, failure mail, and marking files processed only after success.
 */
class FlightLogFtpImportSchedulerTest {

    private final FtpFileFetcher ftpFileFetcher = mock(FtpFileFetcher.class);
    private final MainFlightLogImportService importService = mock(MainFlightLogImportService.class);
    private final SchleppkladdeImportService schleppkladdeService = mock(SchleppkladdeImportService.class);
    private final FtpImportFailureMailService mailService = mock(FtpImportFailureMailService.class);
    private final FtpProperties properties = new FtpProperties();
    private final FtpSettingsProvider provider = mock(FtpSettingsProvider.class);
    private final Clock clock = Clock.fixed(Instant.parse("2027-07-26T21:00:00Z"), ZoneId.of("Europe/Berlin"));
    private final FlightLogFtpImportScheduler scheduler =
            new FlightLogFtpImportScheduler(ftpFileFetcher, importService, schleppkladdeService, mailService, provider, clock);

    @TempDir
    Path tempDir;

    private FetchedFile file;

    @BeforeEach
    void setUp() throws IOException {
        when(provider.current()).thenReturn(properties);
        properties.setEnabled(true);
        properties.setHost("ftp.example.org");
        Path local = tempDir.resolve("bericht.csv");
        Files.writeString(local, "Datum;...\n", StandardCharsets.UTF_8);
        file = new FetchedFile("bericht.csv", "abc", local);
    }

    @Test
    void disabled_doesNothing() {
        properties.setEnabled(false);

        scheduler.importDailyFlightLog();
        scheduler.retryFailedImport();

        verifyNoInteractions(ftpFileFetcher, importService, mailService);
    }

    @Test
    void emptyDirectory_isNormalAndNeverRetried() {
        when(ftpFileFetcher.fetchNewFiles()).thenReturn(List.of());

        scheduler.importDailyFlightLog();
        scheduler.retryFailedImport();

        verify(ftpFileFetcher, times(1)).fetchNewFiles();
        verifyNoInteractions(importService, mailService);
    }

    @Test
    void newFile_isImportedThenMarkedProcessed() {
        List<StagingMainFlightLog> entries = List.of(new StagingMainFlightLog());
        when(ftpFileFetcher.fetchNewFiles()).thenReturn(List.of(file));
        when(importService.importFromStream(any())).thenReturn(entries);
        when(importService.importIdempotent(entries)).thenReturn(new ChunkedDeduplicatingSaver.Result(3, 1));

        scheduler.importDailyFlightLog();
        scheduler.retryFailedImport();

        verify(importService).importIdempotent(entries);
        verify(ftpFileFetcher).markProcessed(file);
        verify(ftpFileFetcher, times(1)).fetchNewFiles();
        verifyNoInteractions(mailService);
    }

    @Test
    void brokenFile_isNotMarkedProcessed() {
        when(ftpFileFetcher.fetchNewFiles()).thenReturn(List.of(file));
        when(importService.importFromStream(any())).thenThrow(new SchleppbetriebImportException("Line 2 has 3 columns"));

        scheduler.importDailyFlightLog();

        verify(ftpFileFetcher, never()).markProcessed(any());
        verify(importService, never()).importIdempotent(anyList());
    }

    @Test
    void missingLocalFile_countsAsFailure() {
        FetchedFile gone = new FetchedFile("weg.csv", "x", tempDir.resolve("weg.csv"));
        when(ftpFileFetcher.fetchNewFiles()).thenReturn(List.of(gone));

        scheduler.importDailyFlightLog();

        verify(ftpFileFetcher, never()).markProcessed(any());
    }

    @Test
    void failure_isRetriedTwiceThenMailed() {
        when(ftpFileFetcher.fetchNewFiles()).thenThrow(new FtpDownloadException("FTP server unreachable"));

        scheduler.importDailyFlightLog();
        verify(mailService, never()).sendFailure(anyString());
        scheduler.retryFailedImport();
        verify(mailService, never()).sendFailure(anyString());
        scheduler.retryFailedImport();
        scheduler.retryFailedImport(); // no fourth attempt

        verify(ftpFileFetcher, times(FlightLogFtpImportScheduler.MAX_ATTEMPTS)).fetchNewFiles();
        verify(mailService).sendFailure(contains("FTP server unreachable"));
        verifyNoInteractions(importService);
    }

    @Test
    void failedFileOnLastAttempt_isMailedWithFileName() {
        when(ftpFileFetcher.fetchNewFiles()).thenReturn(List.of(file));
        when(importService.importFromStream(any())).thenThrow(new SchleppbetriebImportException("kaputt"));

        scheduler.importDailyFlightLog();
        scheduler.retryFailedImport();
        scheduler.retryFailedImport();

        verify(mailService).sendFailure(contains("bericht.csv: kaputt"));
    }

    @Test
    void retryWithoutFirstAttempt_doesNothing() {
        scheduler.retryFailedImport();

        verifyNoInteractions(ftpFileFetcher);
    }

    @Test
    void runNow_returnsResultEvenWhenScheduleDisabled() {
        properties.setEnabled(false);
        List<StagingMainFlightLog> entries = List.of(new StagingMainFlightLog());
        when(ftpFileFetcher.fetchNewFiles()).thenReturn(List.of(file));
        when(importService.importFromStream(any())).thenReturn(entries);
        when(importService.importIdempotent(entries)).thenReturn(new ChunkedDeduplicatingSaver.Result(2, 0));

        FtpImportRunResult result = scheduler.runNow();

        assertThat(result).isEqualTo(new FtpImportRunResult(1, 2, 0, List.of()));
        assertThat(result.failed()).isFalse();
    }

    @Test
    void runNow_afterFailedNight_stopsRetries() {
        when(ftpFileFetcher.fetchNewFiles())
                .thenThrow(new FtpDownloadException("down"))
                .thenReturn(List.of());

        scheduler.importDailyFlightLog();
        scheduler.runNow();
        scheduler.retryFailedImport();

        verify(ftpFileFetcher, times(2)).fetchNewFiles();
        verifyNoInteractions(mailService);
    }

    @Test
    void runNow_withoutHost_isRejected() {
        properties.setHost(" ");

        assertThatThrownBy(scheduler::runNow).isInstanceOf(FtpDownloadException.class);
        verifyNoInteractions(ftpFileFetcher);
    }

    @Test
    void schleppkladdeFormatGoesToTheSchleppkladdeImport() throws Exception {
        properties.setEnabled(true);
        Path local = tempDir.resolve("tagesbericht.csv");
        Files.writeString(local, "\uFEFFID;Vereins-ID;Verein;Startzeitpunkt;Pilot\n1;12;DCB;01.05.2027 10:00;X\n",
                StandardCharsets.UTF_8);
        FetchedFile report = new FetchedFile("tagesbericht.csv", "def", local);
        when(ftpFileFetcher.fetchNewFiles()).thenReturn(List.of(report));
        when(schleppkladdeService.importFile(any()))
                .thenReturn(de.windenshelter.flugbuch.dto.ImportResultDto.builder().imported(1).skipped(0).build());

        scheduler.runNow();

        verify(schleppkladdeService).importFile(any());
        verify(importService, never()).importFromStream(any());
        verify(ftpFileFetcher).markProcessed(report);
    }
}
