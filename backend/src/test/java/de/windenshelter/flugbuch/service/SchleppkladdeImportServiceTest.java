package de.windenshelter.flugbuch.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import de.windenshelter.flugbuch.dto.ImportResultDto;
import de.windenshelter.flugbuch.model.StagingMainFlightLog;
import de.windenshelter.flugbuch.repository.MainFlightLogStagingRepository;

/** Schleppkladde export import (ticket #81). Names are made up. */
class SchleppkladdeImportServiceTest {

    private final MainFlightLogStagingRepository repository = mock(MainFlightLogStagingRepository.class);
    private final SchleppkladdeImportService service = new SchleppkladdeImportService(repository);

    // Shortened copy of the real export header (the real one has 50 columns), with its byte order mark.
    private static final String HEADER = "\uFEFFID;Vereins-ID;Verein;Startzeitpunkt;Landezeit;Piloten-Nr;Pilot;"
            + "Windenfahrer-Nr;Windenfahrer;Startleiter-Nr;Startleiter;Winde;Zusatz;\"Klinkhöhe (m)\";"
            + "Schleppart;Flugprofil;Fluggerät;\"Preis bei Start (EUR)\";Flugprofil-ID";

    private static InputStream csv(String... lines) {
        return new ByteArrayInputStream((HEADER + "\n" + String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void parse_mapsOneLaunch() {
        List<StagingMainFlightLog> result = service.parse(csv(
                "26800;12;DCB;\"14.11.2026 15:22\";;433;\"Erika Musterfrau\";111;\"Hans Beispiel\";433;"
                        + "\"Jonas Probe\";\"GSW 2\";Gast;;Windenschlepp;\"Altbestand: GS Tandem\";;;7"));

        assertThat(result).hasSize(1);
        StagingMainFlightLog f = result.get(0);
        assertThat(f.getExternalId()).isEqualTo(26800);
        assertThat(f.getDatum()).isEqualTo(LocalDate.of(2026, 11, 14));
        assertThat(f.getStartzeit()).isEqualTo(LocalTime.of(15, 22));
        assertThat(f.getLandezeit()).isNull();
        assertThat(f.getMuster()).isEqualTo("GS Tandem");
        assertThat(f.getKennzeichen()).isNull();
        assertThat(f.getPilot()).isEqualTo("Erika Musterfrau");
        assertThat(f.getGaeste()).isEqualTo(1);
        assertThat(f.getFlugart()).isEqualTo("Windenschlepp");
        assertThat(f.getFlugLeiter()).isNull();
        assertThat(f.getGeschleppter()).isEqualTo("GSW 2");
        assertThat(f.getBemerkung()).isNull();
        assertThat(f.getPilotNr()).isEqualTo(433);
        assertThat(f.getWindenfahrer()).isEqualTo("Hans Beispiel");
        assertThat(f.getWindenfahrerNr()).isEqualTo(111);
        assertThat(f.getStartleiter()).isEqualTo("Jonas Probe");
        assertThat(f.getStartleiterNr()).isEqualTo(433);
        assertThat(f.getZusatz()).isEqualTo("Gast");
        assertThat(f.getFlugprofil()).isEqualTo("GS Tandem");
        assertThat(f.getFlugprofilId()).isEqualTo(7);
        assertThat(f.getFlugAnzahl()).isEqualTo(1);
    }

    @Test
    void parse_deviceAndHeightAndPriceWhenGiven() {
        List<StagingMainFlightLog> result = service.parse(csv(
                "1;12;DCB;\"01.05.2026 11:30\";\"01.05.2026 11:41\";5;\"Erika Musterfrau\";0;;0;;Felix 1;;350;"
                        + "Windenschlepp;\"Altbestand: Drachen\";\"Moyes Litespeed\";\"8,50\";"));

        StagingMainFlightLog f = result.get(0);
        assertThat(f.getMuster()).isEqualTo("Moyes Litespeed");
        assertThat(f.getGaeste()).isZero();
        assertThat(f.getLandezeit()).isEqualTo(LocalTime.of(11, 41));
        assertThat(f.getSchleppHoehe()).isEqualTo(350);
        assertThat(f.getBetrag()).isEqualTo(8.5);
        assertThat(f.getFlugLeiter()).isNull();
        assertThat(f.getWindenfahrerNr()).as("0 means nobody").isNull();
        assertThat(f.getStartleiter()).isNull();
        assertThat(f.getFlugprofilId()).isNull();
    }

    @Test
    void parse_rejectsOtherFiles() {
        InputStream other = new ByteArrayInputStream("Datum;Startzeit;Pilot\n01.01.2026;10:00;X\n"
                .getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> service.parse(other))
                .isInstanceOf(SchleppbetriebImportException.class)
                .hasMessageContaining("ID");
    }

    @Test
    void parse_reportsTheLineOfABadTimestamp() {
        assertThatThrownBy(() -> service.parse(csv("7;12;DCB;gestern;;1;X;0;;0;;;;;Windenschlepp;;;")))
                .isInstanceOf(SchleppbetriebImportException.class)
                .hasMessageContaining("Line 2");
    }

    @Test
    @SuppressWarnings("unchecked")
    void store_skipsKnownIdsAndLaunchesFromOtherSources() {
        StagingMainFlightLog known = launch(10, 12, 0, "Erika Musterfrau");
        StagingMainFlightLog fromFtp = launch(11, 13, 0, "Hans  Beispiel");
        StagingMainFlightLog fresh = launch(12, 14, 0, "Jonas Probe");
        StagingMainFlightLog sameMinuteOwnId = launch(13, 14, 0, "Jonas Probe");

        when(repository.findExistingExternalIds(anyCollection())).thenReturn(List.of(10));
        StagingMainFlightLog ftpEntry = launch(null, 13, 0, "hans beispiel");
        when(repository.findByDatumIn(anyCollection())).thenReturn(List.of(ftpEntry));

        ImportResultDto result = service.store(List.of(known, fromFtp, fresh, sameMinuteOwnId));

        assertThat(result.getImported()).isEqualTo(2);
        assertThat(result.getSkipped()).isEqualTo(2);
        ArgumentCaptor<List<StagingMainFlightLog>> saved = ArgumentCaptor.forClass(List.class);
        verify(repository).saveAll(saved.capture());
        assertThat(saved.getValue()).containsExactly(fresh, sameMinuteOwnId);
    }

    private static StagingMainFlightLog launch(Integer id, int hour, int minute, String pilot) {
        return StagingMainFlightLog.builder()
                .externalId(id)
                .datum(LocalDate.of(2026, 8, 8))
                .startzeit(LocalTime.of(hour, minute))
                .pilot(pilot)
                .build();
    }
}
