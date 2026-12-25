package de.windenshelter.flugbuch.model;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Settings of the daily printout and the print computer (ticket #68). Single row, id 1.
 * Kept per database, so staging (own database) stays disabled unless enabled there.
 */
@Entity
@Table(name = "print_client_settings")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PrintClientSettings {

    public static final long SINGLETON_ID = 1L;

    @Id
    private Long id;

    private boolean enabled;
    /** SHA-256 (hex) of the print computer's token; the token itself is shown once and never stored. */
    private String tokenHash;
    private String failureMailTo;
    /** Last time the print computer asked for jobs. */
    private Instant lastSeenAt;
}
