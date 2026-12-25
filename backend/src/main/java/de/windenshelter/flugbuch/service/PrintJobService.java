package de.windenshelter.flugbuch.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import de.windenshelter.flugbuch.configuration.print.PrintProperties;
import de.windenshelter.flugbuch.model.PrintJob;
import de.windenshelter.flugbuch.repository.PrintJobRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Print jobs for the Flugvorbereitungsraum (ticket #68).
 *
 * Process: the day's PDFs become jobs; the print computer on the airfield
 * fetches open jobs over HTTPS, prints them and reports "printed". A job
 * created again for the same day and group replaces an unprinted one, so
 * the computer never prints a day twice by accident.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PrintJobService {

    private final DailyFlightLogPrintService printService;
    private final PrintJobRepository repository;
    private final PrintProperties printProperties;

    @Transactional
    public List<PrintJob> createJobs(LocalDate date) throws IOException {
        List<PrintJob> jobs = new ArrayList<>();
        for (DailyFlightLogPrintService.GeneratedPrint print : printService.generateDailyPrints(date)) {
            repository.deleteAll(repository.findByFlightDateAndCategoryAndPrintedAtIsNull(date, print.category()));
            jobs.add(repository.save(PrintJob.builder()
                    .flightDate(date)
                    .category(print.category())
                    .fileName(print.file().getFileName().toString())
                    .flightCount(print.flightCount())
                    .createdAt(Instant.now())
                    .build()));
        }
        log.info("Print jobs for {}: {}", date, jobs.isEmpty() ? "none (no flights)" : jobs.size());
        return jobs;
    }

    @Transactional(readOnly = true)
    public List<PrintJob> pending() {
        return repository.findByPrintedAtIsNullOrderByCreatedAtAsc();
    }

    @Transactional(readOnly = true)
    public List<PrintJob> recent() {
        return repository.findTop30ByOrderByCreatedAtDesc();
    }

    @Transactional(readOnly = true)
    public byte[] pdf(Long id) throws IOException {
        return Files.readAllBytes(file(get(id)));
    }

    Path file(PrintJob job) {
        return Path.of(printProperties.getOutputDirectory()).resolve(job.getFileName());
    }

    @Transactional
    public void markPrinted(Long id) {
        PrintJob job = get(id);
        if (job.getPrintedAt() == null) {
            job.setPrintedAt(Instant.now());
            repository.save(job);
            log.info("Print job {} ({} {}) printed", id, job.getFlightDate(), job.getCategory());
        }
    }

    /** Unprinted jobs created before {@code before} that nobody was told about yet. */
    @Transactional(readOnly = true)
    public List<PrintJob> overdue(Instant before) {
        return repository.findByPrintedAtIsNullAndFailureMailedAtIsNullAndCreatedAtBefore(before);
    }

    @Transactional
    public void markFailureMailed(List<PrintJob> jobs) {
        Instant now = Instant.now();
        jobs.forEach(j -> j.setFailureMailedAt(now));
        repository.saveAll(jobs);
    }

    private PrintJob get(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Print job " + id + " not found"));
    }
}
