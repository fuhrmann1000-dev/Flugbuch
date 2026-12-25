package de.windenshelter.flugbuch.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.Test;

import de.windenshelter.flugbuch.model.PrintCategory;
import de.windenshelter.flugbuch.model.PrintClientSettings;
import de.windenshelter.flugbuch.model.PrintJob;

/** Process of the daily printout (ticket #68): only when enabled, mail for unprinted jobs. */
class DailyFlightLogPrintSchedulerTest {

    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    private final PrintJobService printJobService = mock(PrintJobService.class);
    private final PrintClientSettingsService settingsService = mock(PrintClientSettingsService.class);
    private final PrintFailureMailService mailService = mock(PrintFailureMailService.class);
    private final Clock clock = Clock.fixed(Instant.parse("2027-07-26T21:00:00Z"), BERLIN);
    private final DailyFlightLogPrintScheduler scheduler =
            new DailyFlightLogPrintScheduler(printJobService, settingsService, mailService, "flugbuch@x.de", clock);

    private void settings(boolean enabled, String mailTo) {
        when(settingsService.get()).thenReturn(PrintClientSettings.builder().enabled(enabled).failureMailTo(mailTo).build());
    }

    private static PrintJob job() {
        return PrintJob.builder().id(1L).flightDate(LocalDate.of(2027, 7, 25)).category(PrintCategory.UL)
                .fileName("f.pdf").createdAt(Instant.parse("2027-07-25T21:00:00Z")).build();
    }

    @Test
    void disabled_createsNothing() {
        settings(false, null);

        scheduler.printDailyFlightLog();
        scheduler.reportUnprinted();

        verifyNoInteractions(printJobService, mailService);
    }

    @Test
    void enabled_createsJobsForToday_andSurvivesErrors() throws IOException {
        settings(true, null);
        when(printJobService.createJobs(LocalDate.of(2027, 7, 26))).thenThrow(new IOException("disk full"));

        scheduler.printDailyFlightLog();

        verify(printJobService).createJobs(LocalDate.of(2027, 7, 26));
    }

    @Test
    void unprintedJobs_areMailedAndMarked() {
        settings(true, "admin@x.de");
        List<PrintJob> overdue = List.of(job());
        when(printJobService.overdue(any())).thenReturn(overdue);
        when(mailService.send("admin@x.de", "flugbuch@x.de", overdue)).thenReturn(true);

        scheduler.reportUnprinted();

        verify(printJobService).markFailureMailed(overdue);
    }

    @Test
    void mailFails_jobsStayUnmarked() {
        settings(true, "admin@x.de");
        when(printJobService.overdue(any())).thenReturn(List.of(job()));
        when(mailService.send(eq("admin@x.de"), any(), anyList())).thenReturn(false);

        scheduler.reportUnprinted();

        verify(printJobService, never()).markFailureMailed(anyList());
    }

    @Test
    void nothingOverdue_orNoRecipient_sendsNothing() {
        settings(true, null);
        when(printJobService.overdue(any())).thenReturn(List.of());
        scheduler.reportUnprinted();

        when(printJobService.overdue(any())).thenReturn(List.of(job()));
        scheduler.reportUnprinted();

        verifyNoInteractions(mailService);
    }
}
