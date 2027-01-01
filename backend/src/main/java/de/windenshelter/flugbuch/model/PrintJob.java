package de.windenshelter.flugbuch.model;

import java.time.Instant;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One PDF waiting to be printed in the Flugvorbereitungsraum (ticket #68).
 * The print computer there fetches open jobs, prints them and reports back.
 */
@Entity
@Table(name = "print_jobs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PrintJob {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private LocalDate flightDate;

    // varchar instead of a MySQL ENUM, so a new group needs no schema change (ticket #85).
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, columnDefinition = "varchar(20)")
    private PrintCategory category;

    /** File name inside print.output-directory. */
    @Column(nullable = false)
    private String fileName;

    private int flightCount;

    @Column(nullable = false)
    private Instant createdAt;

    private Instant printedAt;

    /** When the admin was mailed because the job was still unprinted the next morning. */
    private Instant failureMailedAt;
}
