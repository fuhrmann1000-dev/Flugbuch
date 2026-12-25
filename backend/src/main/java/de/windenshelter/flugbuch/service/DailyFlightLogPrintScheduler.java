package de.windenshelter.flugbuch.service;

import java.io.IOException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import de.windenshelter.flugbuch.model.PrintClientSettings;
import de.windenshelter.flugbuch.model.PrintJob;
import lombok.extern.slf4j.Slf4j;

/**
 * Daily printout for the Flugvorbereitungsraum (ticket #68).
 * <ol>
 *   <li>23:00 - after the Schleppkladde import at 22:00 - create the day's
 *       print jobs (UL and HG/GS separately, nothing on days without flights).</li>
 *   <li>The print computer on the airfield fetches and prints them.</li>
 *   <li>08:00 - jobs still unprinted are mailed to the admin with the PDFs.</li>
 * </ol>
 * Nothing happens unless printing is enabled in the admin settings, which is
 * only ever done in production.
 */
@Slf4j
@Component
public class DailyFlightLogPrintScheduler {

    private final PrintJobService printJobService;
    private final PrintClientSettingsService settingsService;
    private final PrintFailureMailService failureMailService;
    private final String mailFrom;
    private final Clock clock;

    @Autowired
    public DailyFlightLogPrintScheduler(PrintJobService printJobService,
                                        PrintClientSettingsService settingsService,
                                        PrintFailureMailService failureMailService,
                                        @Value("${ftp.mail-from:}") String mailFrom) {
        this(printJobService, settingsService, failureMailService, mailFrom, Clock.systemDefaultZone());
    }

    DailyFlightLogPrintScheduler(PrintJobService printJobService, PrintClientSettingsService settingsService,
                                 PrintFailureMailService failureMailService, String mailFrom, Clock clock) {
        this.printJobService = printJobService;
        this.settingsService = settingsService;
        this.failureMailService = failureMailService;
        this.mailFrom = mailFrom;
        this.clock = clock;
    }

    @Scheduled(cron = "${print.job-cron:0 0 23 * * *}")
    public void printDailyFlightLog() {
        if (!settingsService.get().isEnabled()) {
            log.debug("Daily printout disabled, skipping");
            return;
        }
        LocalDate today = LocalDate.now(clock);
        try {
            printJobService.createJobs(today);
        } catch (IOException | RuntimeException e) {
            log.error("Daily printout for {} failed: {}", today, e.getMessage(), e);
        }
    }

    @Scheduled(cron = "${print.check-cron:0 0 8 * * *}")
    public void reportUnprinted() {
        PrintClientSettings settings = settingsService.get();
        if (!settings.isEnabled()) {
            return;
        }
        List<PrintJob> overdue = printJobService.overdue(
                LocalDate.now(clock).atTime(LocalTime.of(7, 0)).atZone(clock.getZone()).toInstant());
        if (overdue.isEmpty()) {
            return;
        }
        log.warn("{} daily printout(s) not printed yet", overdue.size());
        if (settings.getFailureMailTo() == null) {
            log.warn("No failure mail address set for the printout, nobody is told");
            return;
        }
        if (failureMailService.send(settings.getFailureMailTo(), mailFrom, overdue)) {
            printJobService.markFailureMailed(overdue);
        }
    }
}
