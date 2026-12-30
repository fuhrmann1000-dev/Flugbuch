package de.windenshelter.flugbuch.controller;

import java.io.IOException;
import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import de.windenshelter.flugbuch.dto.PrintJobDto;
import de.windenshelter.flugbuch.dto.PrintSettingsDto;
import de.windenshelter.flugbuch.dto.PrintSettingsRequest;
import de.windenshelter.flugbuch.model.PrintClientSettings;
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

    private static PrintSettingsDto toDto(PrintClientSettings s) {
        return new PrintSettingsDto(s.isEnabled(), s.getFailureMailTo(), s.getTokenHash() != null, s.getLastSeenAt());
    }
}
