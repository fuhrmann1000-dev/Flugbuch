package de.windenshelter.flugbuch.controller;

import java.io.IOException;
import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import de.windenshelter.flugbuch.dto.PrintJobDto;
import de.windenshelter.flugbuch.service.PrintClientSettingsService;
import de.windenshelter.flugbuch.service.PrintJobService;
import lombok.RequiredArgsConstructor;

/**
 * Endpoints for the print computer in the Flugvorbereitungsraum (ticket #68).
 * No user login: the computer sends its own token in {@code X-Print-Token},
 * which can only fetch print jobs and mark them printed.
 */
@RestController
@RequestMapping("/api/v1/print-client")
@RequiredArgsConstructor
public class PrintClientController {

    static final String TOKEN_HEADER = "X-Print-Token";

    private final PrintClientSettingsService settingsService;
    private final PrintJobService printJobService;

    @GetMapping("/jobs")
    public List<PrintJobDto> pending(@RequestHeader(value = TOKEN_HEADER, required = false) String token) {
        authorize(token);
        return printJobService.pending().stream().map(PrintJobDto::of).toList();
    }

    @GetMapping("/jobs/{id}/pdf")
    public ResponseEntity<byte[]> pdf(@RequestHeader(value = TOKEN_HEADER, required = false) String token,
                                      @PathVariable Long id) throws IOException {
        authorize(token);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"job-" + id + ".pdf\"")
                .body(printJobService.pdf(id));
    }

    @PostMapping("/jobs/{id}/printed")
    public ResponseEntity<Void> printed(@RequestHeader(value = TOKEN_HEADER, required = false) String token,
                                        @PathVariable Long id) {
        authorize(token);
        printJobService.markPrinted(id);
        return ResponseEntity.noContent().build();
    }

    private void authorize(String token) {
        if (!settingsService.verifyAndTouch(token)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid print token");
        }
    }
}
