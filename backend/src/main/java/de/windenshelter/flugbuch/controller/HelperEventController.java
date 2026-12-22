package de.windenshelter.flugbuch.controller;

import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import de.windenshelter.flugbuch.dto.HelperDayCoverageDto;
import de.windenshelter.flugbuch.dto.HelperEventDto;
import de.windenshelter.flugbuch.dto.HelperEventRequest;
import de.windenshelter.flugbuch.service.HelperEventService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/**
 * Helper events (ticket #66). {@code GET /open} is public; everything else
 * needs ORGANIZER or ADMIN - enforced in {@code SecurityConfig}.
 */
@RestController
@RequestMapping("/api/v1/helper-events")
@RequiredArgsConstructor
public class HelperEventController {

    private final HelperEventService helperEventService;

    @GetMapping("/open")
    public List<HelperEventDto> listOpen() {
        return helperEventService.listOpen();
    }

    @GetMapping
    public List<HelperEventDto> listAll() {
        return helperEventService.listAll();
    }

    @PostMapping
    public ResponseEntity<HelperEventDto> create(@Valid @RequestBody HelperEventRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(helperEventService.create(request));
    }

    @PutMapping("/{id}")
    public HelperEventDto update(@PathVariable Long id, @Valid @RequestBody HelperEventRequest request) {
        return helperEventService.update(id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        helperEventService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/coverage")
    public List<HelperDayCoverageDto> coverage(@PathVariable Long id) {
        return helperEventService.coverage(id);
    }

    @GetMapping("/{id}/export")
    public ResponseEntity<byte[]> export(@PathVariable Long id) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"helfer-" + id + ".csv\"")
                .contentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
                .body(helperEventService.exportCsv(id));
    }
}
