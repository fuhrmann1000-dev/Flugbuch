package de.windenshelter.flugbuch.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;
import org.thymeleaf.context.IContext;

import de.windenshelter.flugbuch.configuration.print.PrintProperties;
import de.windenshelter.flugbuch.dto.FlightLogEntryDto;
import de.windenshelter.flugbuch.dto.FlightSearchCriteria;
import de.windenshelter.flugbuch.dto.PrintableFlightRow;
import de.windenshelter.flugbuch.model.PrintCategory;

/**
 * Plain Mockito unit tests for {@link DailyFlightLogPrintService} - no Spring
 * context or database required. {@link FlightService} and Thymeleaf's
 * {@link TemplateEngine} are mocked, since their own behaviour is already
 * covered elsewhere; what's tested here is the row-formatting logic and that
 * a real PDF file ends up on disk (OpenHTMLtoPDF itself is not mocked, so
 * this also proves the builder is wired up correctly).
 */
class DailyFlightLogPrintServiceTest {

    private final FlightService flightService = mock(FlightService.class);
    private final TemplateEngine templateEngine = mock(TemplateEngine.class);
    private final PrintProperties printProperties = new PrintProperties();

    private DailyFlightLogPrintService service;

    @TempDir
    Path tempDir;

    private void initService() {
        printProperties.setOutputDirectory(tempDir.toString());
        service = new DailyFlightLogPrintService(flightService, templateEngine, printProperties);
    }

    private FlightLogEntryDto sampleFlight() {
        FlightLogEntryDto dto = new FlightLogEntryDto();
        dto.setDate(LocalDate.of(2026, 8, 18));
        dto.setStartTime(LocalTime.of(9, 30));
        dto.setLandingTime(LocalTime.of(9, 58));
        dto.setAircraftType("ASK 21");
        dto.setRegistration("D-1234");
        dto.setPilot("Max Mustermann");
        dto.setGuests(0);
        dto.setFlightType("Schulung");
        dto.setDepartureAirfield("EDKA");
        dto.setDestinationAirfield("EDKA");
        dto.setFlightDirector("Erika Musterfrau");
        dto.setTowedAircraft(null);
        dto.setTowHeight(null);
        dto.setAmount(null);
        dto.setRemarks(null);
        dto.setFlightCount(1);
        return dto;
    }

    // -------------------------------------------------------------------
    // generateDailyPrint
    // -------------------------------------------------------------------

    private FlightLogEntryDto hangGliderFlight() {
        FlightLogEntryDto dto = sampleFlight();
        dto.setRegistration(null);
        dto.setAircraftType("Drachen");
        dto.setFlightCount(3);
        return dto;
    }

    private void stubTemplate() {
        when(templateEngine.process(org.mockito.ArgumentMatchers.startsWith("flight-log-"), any(IContext.class)))
                .thenReturn("<html><body><h1>Flugbuch</h1></body></html>");
    }

    @Test
    void generateDailyPrints_bothGroups_writesTwoValidPdfs() throws IOException {
        initService();
        when(flightService.findAll(any(FlightSearchCriteria.class), eq(Pageable.unpaged())))
                .thenReturn(new PageImpl<>(List.of(sampleFlight(), hangGliderFlight())));
        stubTemplate();

        List<DailyFlightLogPrintService.GeneratedPrint> prints = service.generateDailyPrints(LocalDate.of(2026, 8, 18));

        assertThat(prints).extracting(p -> p.file().getFileName().toString())
                .containsExactly("flugbuch-2026-08-18-ul.pdf", "flugbuch-2026-08-18-hg-gs.pdf");
        for (DailyFlightLogPrintService.GeneratedPrint p : prints) {
            byte[] bytes = Files.readAllBytes(p.file());
            assertThat(new String(bytes, 0, 4, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF");
            assertThat(p.flightCount()).isEqualTo(1);
        }
    }

    @Test
    void generateDailyPrints_onlyHangGliders_writesOnePdf() throws IOException {
        initService();
        when(flightService.findAll(any(FlightSearchCriteria.class), eq(Pageable.unpaged())))
                .thenReturn(new PageImpl<>(List.of(hangGliderFlight())));
        stubTemplate();

        List<DailyFlightLogPrintService.GeneratedPrint> prints = service.generateDailyPrints(LocalDate.of(2026, 8, 18));

        assertThat(prints).singleElement().satisfies(p -> assertThat(p.category()).isEqualTo(PrintCategory.HG_GS));
        org.mockito.Mockito.verify(templateEngine).process(eq("flight-log-hg-gs"), any(IContext.class));
    }

    @Test
    void generateDailyPrints_noFlights_writesNothing() throws IOException {
        initService();
        when(flightService.findAll(any(FlightSearchCriteria.class), eq(Pageable.unpaged())))
                .thenReturn(Page.empty());

        assertThat(service.generateDailyPrints(LocalDate.of(2026, 8, 19))).isEmpty();
        try (var files = Files.list(tempDir)) {
            assertThat(files).isEmpty();
        }
    }

    @Test
    void generateDailyPrints_passesTitleAndRowsToTheCardTemplate() throws IOException {
        initService();
        when(flightService.findAll(any(FlightSearchCriteria.class), eq(Pageable.unpaged())))
                .thenReturn(new PageImpl<>(List.of(sampleFlight())));
        stubTemplate();

        service.generateDailyPrints(LocalDate.of(2026, 8, 18));

        ArgumentCaptor<Context> contextCaptor = ArgumentCaptor.forClass(Context.class);
        org.mockito.Mockito.verify(templateEngine).process(eq("flight-log-ul"), contextCaptor.capture());
        Context context = contextCaptor.getValue();

        assertThat(context.getVariable("title")).isEqualTo("Flugbuch UL");
        assertThat(context.getVariable("subtitle")).isEqualTo("18.08.2026 - Altes Lager (EDPU)");

        @SuppressWarnings("unchecked")
        List<PrintableFlightRow> rows = (List<PrintableFlightRow>) context.getVariable("rows");
        assertThat(rows).hasSize(1);
        PrintableFlightRow row = rows.get(0);
        assertThat(row.getTimeRange()).isEqualTo("09:30 - 09:58");
        assertThat(row.getAircraftType()).isEqualTo("ASK 21");
        assertThat(row.getRegistration()).isEqualTo("D-1234");
        assertThat(row.getPilot()).isEqualTo("Max Mustermann");
        assertThat(row.getGuests()).isEqualTo("0");
        assertThat(row.getRoute()).isEqualTo("EDKA -> EDKA");
        assertThat(row.getTowedAircraft()).isEqualTo("-");
        assertThat(row.getAmount()).isEqualTo("-");
        assertThat(row.getRemarks()).isEqualTo("-");
    }

    @Test
    void generateDailyPrints_createsOutputDirectoryIfMissing() throws IOException {
        printProperties.setOutputDirectory(tempDir.resolve("nested/print-dir").toString());
        service = new DailyFlightLogPrintService(flightService, templateEngine, printProperties);
        when(flightService.findAll(any(FlightSearchCriteria.class), eq(Pageable.unpaged())))
                .thenReturn(new PageImpl<>(List.of(hangGliderFlight())));
        stubTemplate();

        List<DailyFlightLogPrintService.GeneratedPrint> prints = service.generateDailyPrints(LocalDate.of(2026, 8, 20));

        assertThat(Files.exists(prints.getFirst().file())).isTrue();
    }

    // -------------------------------------------------------------------
    // generateExportPdf
    // -------------------------------------------------------------------

    @Test
    void generateExportPdf_returnsValidPdfBytes() throws IOException {
        initService();
        Page<FlightLogEntryDto> page = new PageImpl<>(List.of(sampleFlight()));
        when(flightService.findAll(any(FlightSearchCriteria.class), eq(FlightExportService.EXPORT_SORT)))
                .thenReturn(page);
        when(templateEngine.process(eq("flight-log-print"), any(IContext.class)))
                .thenReturn("<html><body><h1>Flugbuch</h1></body></html>");

        byte[] pdf = service.generateExportPdf(new FlightSearchCriteria(), "Flugbuch - Gesamtauszug", "Alle Einträge");

        assertThat(new String(pdf, 0, 4, StandardCharsets.ISO_8859_1)).isEqualTo("%PDF");
    }

    @Test
    void generateExportPdf_passesGivenTitleAndSubtitleToTheTemplate() throws IOException {
        initService();
        when(flightService.findAll(any(FlightSearchCriteria.class), eq(FlightExportService.EXPORT_SORT)))
                .thenReturn(Page.empty());
        when(templateEngine.process(eq("flight-log-print"), any(IContext.class)))
                .thenReturn("<html><body>irrelevant for this test</body></html>");

        service.generateExportPdf(new FlightSearchCriteria(), "Flugbuch - Jahresauszug 2026",
                "Zeitraum: 01.01.2026 - 31.12.2026");

        ArgumentCaptor<Context> contextCaptor = ArgumentCaptor.forClass(Context.class);
        org.mockito.Mockito.verify(templateEngine).process(eq("flight-log-print"), contextCaptor.capture());
        Context context = contextCaptor.getValue();

        assertThat(context.getVariable("title")).isEqualTo("Flugbuch - Jahresauszug 2026");
        assertThat(context.getVariable("subtitle")).isEqualTo("Zeitraum: 01.01.2026 - 31.12.2026");
    }

    @Test
    void generateDailyPrints_from2027_allFlightsOnOnePrintoutInTimeOrder() throws IOException {
        initService();
        FlightLogEntryDto late = sampleFlight();
        late.setStartTime(LocalTime.of(14, 0));
        late.setLandingTime(LocalTime.of(14, 30));
        FlightLogEntryDto early = hangGliderFlight();
        early.setStartTime(LocalTime.of(8, 15));
        FlightLogEntryDto noTime = hangGliderFlight();
        noTime.setStartTime(null);
        noTime.setLandingTime(null);
        noTime.setPilot("Ohne Zeit");
        when(flightService.findAll(any(FlightSearchCriteria.class), eq(Pageable.unpaged())))
                .thenReturn(new PageImpl<>(List.of(noTime, late, early)));
        stubTemplate();

        List<DailyFlightLogPrintService.GeneratedPrint> prints = service.generateDailyPrints(LocalDate.of(2027, 3, 1));

        assertThat(prints).extracting(p -> p.file().getFileName().toString())
                .containsExactly("flugbuch-2027-03-01-alle.pdf");
        ArgumentCaptor<Context> contextCaptor = ArgumentCaptor.forClass(Context.class);
        org.mockito.Mockito.verify(templateEngine).process(eq("flight-log-all"), contextCaptor.capture());
        assertThat(contextCaptor.getValue().getVariable("title")).isEqualTo("Flugbuch");
        @SuppressWarnings("unchecked")
        List<PrintableFlightRow> rows = (List<PrintableFlightRow>) contextCaptor.getValue().getVariable("rows");
        assertThat(rows).extracting(PrintableFlightRow::getTimeRange)
                .containsExactly("08:15 - 09:58", "14:00 - 14:30", "-");
    }

    @Test
    void generateDailyPrints_before2027_staysSeparated() throws IOException {
        initService();
        when(flightService.findAll(any(FlightSearchCriteria.class), eq(Pageable.unpaged())))
                .thenReturn(new PageImpl<>(List.of(sampleFlight(), hangGliderFlight())));
        stubTemplate();

        assertThat(service.generateDailyPrints(LocalDate.of(2026, 12, 31)))
                .extracting(DailyFlightLogPrintService.GeneratedPrint::category)
                .containsExactly(PrintCategory.UL, PrintCategory.HG_GS);
    }
}
