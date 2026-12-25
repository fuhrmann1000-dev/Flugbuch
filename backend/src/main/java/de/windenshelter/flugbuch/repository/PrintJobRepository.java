package de.windenshelter.flugbuch.repository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import de.windenshelter.flugbuch.model.PrintCategory;
import de.windenshelter.flugbuch.model.PrintJob;

@Repository
public interface PrintJobRepository extends JpaRepository<PrintJob, Long> {

    List<PrintJob> findByPrintedAtIsNullOrderByCreatedAtAsc();

    List<PrintJob> findByFlightDateAndCategoryAndPrintedAtIsNull(LocalDate flightDate, PrintCategory category);

    List<PrintJob> findByPrintedAtIsNullAndFailureMailedAtIsNullAndCreatedAtBefore(Instant before);

    List<PrintJob> findTop30ByOrderByCreatedAtDesc();
}
