package de.windenshelter.flugbuch.controller;

import java.io.IOException;
import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import de.windenshelter.flugbuch.dto.PrintJobDto;
import de.windenshelter.flugbuch.dto.PrintSettingsDto;
import de.windenshelter.flugbuch.dto.PrintSettingsRequest;
import de.windenshelter.flugbuch.model.PrintCategory;
import de.windenshelter.flugbuch.model.PrintClientSettings;
import de.windenshelter.flugbuch.service.DailyFlightLogPrintService;
import de.windenshelter.flugbuch.service.PrintClientSettingsService;
import de.windenshelter.flugbuch.service.PrintJobService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** Admin side of the daily printout (ticket #68). ADMIN only via /api/v1/admin/**. */
@Slf4j
@RestController
@RequestMapping("/api/v1/admin/print")
@RequiredArgsConstructor
public class AdminPrintController {

    private final PrintClientSettingsService settingsService;
    private final PrintJobService printJobService;
    private final DailyFlightLogPrintService printService;

    /** Longest period for one printout over a period: a year plus a leap day. */
    static final int MAX_RANGE_DAYS = 366;

    @GetMapping("/settings")
    public PrintSettingsDto getSettings() {
        return toDto(settingsService.get());
    }

    @PutMapping("/settings")
    public PrintSettingsDto saveSettings(@Valid @RequestBody PrintSettingsRequest request, Principal principal) {
        return toDto(settingsService.save(request.enabled(), request.failureMailTo(), principal.getName()));
    }

    /** New token for the print computer, returned once in plain text. */
    @PostMapping("/token")
    public Map<String, String> newToken(Principal principal) {
        return Map.of("token", settingsService.newToken(principal.getName()));
    }

    @GetMapping("/jobs")
    public List<PrintJobDto> recentJobs() {
        return printJobService.recent().stream().map(PrintJobDto::of).toList();
    }

    /** Creates the printouts of a day again, e.g. to reprint; works even while printing is disabled. */
    @PostMapping("/jobs")
    public List<PrintJobDto> reprint(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date)
            throws IOException {
        try {
            return printJobService.createJobs(date).stream().map(PrintJobDto::of).toList();
        } catch (IOException | RuntimeException e) {
            log.error("Printout for {} could not be created: {}", date, e.getMessage(), e);
            throw e;
        }
    }

    /**
     * One PDF over a period, day by day (ticket #81): every flying day starts
     * on a new page. 404 when the period has no flights of this group.
     */
    @GetMapping("/range")
    public ResponseEntity<byte[]> rangePdf(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam PrintCategory category) throws IOException {
        checkRange(from, to);
        DailyFlightLogPrintService.RangePrint print = printService.generateRangePdf(from, to, category);
        if (print.dayCount() == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No flights in this period");
        }
        log.info("Printout {} {} to {}: {} days, {} flights", category, from, to, print.dayCount(), print.flightCount());
        String fileName = "flugbuch-" + from + "-bis-" + to + "-" + category.fileSuffix() + ".pdf";
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(fileName).build().toString())
                .body(print.pdf());
    }

    /**
     * Sends every day of a period to the print computer (ticket #81): one job
     * per flying day and group, like the nightly printout.
     */
    @PostMapping("/jobs/range")
    public List<PrintJobDto> printRange(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) throws IOException {
        checkRange(from, to);
        List<PrintJobDto> jobs = new java.util.ArrayList<>();
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            printJobService.createJobs(day).stream().map(PrintJobDto::of).forEach(jobs::add);
        }
        log.info("Print jobs {} to {}: {}", from, to, jobs.size());
        return jobs;
    }

    private static void checkRange(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The end date is before the start date");
        }
        if (from.plusDays(MAX_RANGE_DAYS).isBefore(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The period is longer than one year");
        }
    }

    private static PrintSettingsDto toDto(PrintClientSettings s) {
        return new PrintSettingsDto(s.isEnabled(), s.getFailureMailTo(), s.getTokenHash() != null, s.getLastSeenAt());
    }
}
