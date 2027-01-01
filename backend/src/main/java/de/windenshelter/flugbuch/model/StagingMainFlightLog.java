package de.windenshelter.flugbuch.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalTime;

@Entity
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StagingMainFlightLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true)
    private Integer externalId;

    private LocalDate datum;
    private LocalTime startzeit;
    private LocalTime landezeit;
    private String muster;
    private String kennzeichen;
    private String pilot;
    private Integer gaeste;
    private String flugart;
    private String startPlatz;
    private String zielPlatz;
    private String flugLeiter;
    private String geschleppter;
    private Integer schleppHoehe;
    private Double betrag;
    private String bemerkung;
    private Integer flugAnzahl;

    // Club winch launches from the Schleppkladde (ticket #88); empty for every other flight.
    // The Schleppkladde ID is externalId, the winch is geschleppter, the launch type is flugart.
    private Integer pilotNr;
    private String windenfahrer;
    private Integer windenfahrerNr;
    private String startleiter;
    private Integer startleiterNr;
    private String zusatz;
    private String flugprofil;
    private Integer flugprofilId;


}
