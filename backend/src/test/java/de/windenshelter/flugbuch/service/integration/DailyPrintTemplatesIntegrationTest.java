package de.windenshelter.flugbuch.service.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import de.windenshelter.flugbuch.dto.FlightLogEntryDto;
import de.windenshelter.flugbuch.dto.FlightSearchCriteria;
import de.windenshelter.flugbuch.model.PrintCategory;
import de.windenshelter.flugbuch.service.DailyFlightLogPrintService;
import de.windenshelter.flugbuch.service.FlightService;

/**
 * Renders both real printout templates (UL, HG/GS) with the real Thymeleaf
 * engine and OpenHTMLtoPDF, so a broken expression in a template fails here
 * and not at 23:00 in production (ticket #68).
 */
@SpringBootTest(properties = "print.output-directory=${java.io.tmpdir}/flugbuch-template-test")
class DailyPrintTemplatesIntegrationTest {

    @Autowired
    private DailyFlightLogPrintService service;
    @MockitoBean
    private FlightService flightService;

    private static FlightLogEntryDto flight(String registration, String towed, Integer towHeight, String remarks) {
        FlightLogEntryDto dto = new FlightLogEntryDto();
        dto.setDate(LocalDate.of(2026, 7, 26));
        dto.setStartTime(LocalTime.of(9, 30));
        dto.setLandingTime(LocalTime.of(9, 52));
        dto.setAircraftType(registration == null ? "Drachen" : "Ikarus C42");
        dto.setRegistration(registration);
        dto.setPilot("Erika Musterfrau");
        dto.setGuests(registration == null ? 0 : 1);
        dto.setFlightType("Schlepp");
        dto.setDepartureAirfield("EDPU");
        dto.setDestinationAirfield("EDPU");
        dto.setFlightDirector("Hans Beispiel");
        dto.setTowedAircraft(towed);
        dto.setTowHeight(towHeight);
        dto.setAmount(registration == null ? null : 25.0);
        dto.setRemarks(remarks);
        dto.setFlightCount(1);
        return dto;
    }

    @Test
    void bothLayoutsRenderToPdf() throws Exception {
        given(flightService.findAll(any(FlightSearchCriteria.class), any(Pageable.class))).willReturn(new PageImpl<>(List.of(
                flight("D-MXYZ", "Jonas Probe", 600, "Seitenwind"),
                flight("D-MABC", null, null, null),
                flight(null, "D-MXYZ", 500, "Erster Alleinflug"),
                flight(null, null, null, null))));

        List<DailyFlightLogPrintService.GeneratedPrint> prints = service.generateDailyPrints(LocalDate.of(2026, 7, 26));

        assertThat(prints).extracting(DailyFlightLogPrintService.GeneratedPrint::category)
                .containsExactlyInAnyOrder(PrintCategory.UL, PrintCategory.HG_GS);
        for (DailyFlightLogPrintService.GeneratedPrint print : prints) {
            byte[] bytes = Files.readAllBytes(print.file());
            assertThat(new String(bytes, 0, 4, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF");
            assertThat(bytes.length).isGreaterThan(1000);
            assertThat(print.flightCount()).isEqualTo(2);
        }
    }

    @Test
    void periodPrintoutRendersEveryDayOfTheGroup() throws Exception {
        FlightLogEntryDto secondDay = flight(null, "GSW 1", null, "Windenfahrer: Hans Beispiel");
        secondDay.setDate(LocalDate.of(2026, 7, 27));
        secondDay.setLandingTime(null);
        given(flightService.findAll(any(FlightSearchCriteria.class), any(Pageable.class))).willReturn(new PageImpl<>(List.of(
                flight(null, null, null, null),
                flight("D-MXYZ", null, null, null),
                secondDay)));

        DailyFlightLogPrintService.RangePrint print = service.generateRangePdf(
                LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 31), PrintCategory.HG_GS);

        assertThat(print.dayCount()).isEqualTo(2);
        assertThat(print.flightCount()).isEqualTo(2);
        assertThat(new String(print.pdf(), 0, 4, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF");
    }

    @Test
    void from2027OneCombinedPrintoutWithAllFlights() throws Exception {
        FlightLogEntryDto ul = flight("D-MXYZ", "Jonas Probe", 600, "Seitenwind");
        FlightLogEntryDto winch = flight(null, "GSW 1", null, "Windenfahrer: Hans Beispiel");
        FlightLogEntryDto school = flight(null, null, null, null);
        for (FlightLogEntryDto f : List.of(ul, winch, school)) {
            f.setDate(LocalDate.of(2027, 5, 1));
        }
        winch.setLandingTime(null);
        school.setStartTime(null);
        school.setLandingTime(null);
        given(flightService.findAll(any(FlightSearchCriteria.class), any(Pageable.class)))
                .willReturn(new PageImpl<>(List.of(school, ul, winch)));

        List<DailyFlightLogPrintService.GeneratedPrint> prints = service.generateDailyPrints(LocalDate.of(2027, 5, 1));

        assertThat(prints).hasSize(1);
        assertThat(prints.get(0).category()).isEqualTo(PrintCategory.ALL);
        assertThat(prints.get(0).flightCount()).isEqualTo(3);
        assertThat(prints.get(0).file().getFileName().toString()).isEqualTo("flugbuch-2027-05-01-alle.pdf");
        byte[] bytes = Files.readAllBytes(prints.get(0).file());
        assertThat(new String(bytes, 0, 4, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF");
    }

    private static FlightLogEntryDto winchLaunch(LocalDate date, int id) {
        FlightLogEntryDto dto = flight(null, "GSW 2", null, null);
        dto.setDate(date);
        dto.setLandingTime(null);
        dto.setFlightDirector(null);
        dto.setDepartureAirfield(null);
        dto.setDestinationAirfield(null);
        dto.setFlightType("Windenschlepp");
        dto.setSchleppkladdeId(id);
        dto.setPilotNumber(433);
        dto.setWinchDriver("Hans Beispiel");
        dto.setWinchDriverNumber(111);
        dto.setLaunchDirector("Jonas Probe");
        dto.setLaunchDirectorNumber(207);
        dto.setLaunchExtra("Gast");
        dto.setFlightProfile("GS Tandem");
        dto.setFlightProfileId(7);
        return dto;
    }

    @Test
    void winchOnlyDayUsesTheSchleppkladdeTable() throws Exception {
        LocalDate day = LocalDate.of(2026, 11, 14);
        given(flightService.findAll(any(FlightSearchCriteria.class), any(Pageable.class)))
                .willReturn(new PageImpl<>(List.of(winchLaunch(day, 26800), winchLaunch(day, 26801))));

        List<DailyFlightLogPrintService.GeneratedPrint> prints = service.generateDailyPrints(day);

        assertThat(prints).singleElement().satisfies(p -> {
            assertThat(p.category()).isEqualTo(PrintCategory.HG_GS);
            assertThat(new String(Files.readAllBytes(p.file()), 0, 4, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF");
        });
    }

    @Test
    void combinedDayMixesWinchLaunchesAndUlFlights() throws Exception {
        LocalDate day = LocalDate.of(2027, 6, 5);
        FlightLogEntryDto ul = flight("D-MXYZ", "Jonas Probe", 600, null);
        ul.setDate(day);
        given(flightService.findAll(any(FlightSearchCriteria.class), any(Pageable.class)))
                .willReturn(new PageImpl<>(List.of(ul, winchLaunch(day, 30001))));

        DailyFlightLogPrintService.RangePrint print = service.generateRangePdf(day, day, PrintCategory.ALL);

        assertThat(print.flightCount()).isEqualTo(2);
        assertThat(new String(print.pdf(), 0, 4, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF");
    }
}
