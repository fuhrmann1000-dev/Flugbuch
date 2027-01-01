package de.windenshelter.flugbuch.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;

import de.windenshelter.flugbuch.configuration.print.PrintProperties;
import de.windenshelter.flugbuch.dto.FlightLogEntryDto;
import de.windenshelter.flugbuch.model.PrintCategory;
import de.windenshelter.flugbuch.dto.FlightSearchCriteria;
import de.windenshelter.flugbuch.dto.PrintDay;
import de.windenshelter.flugbuch.dto.PrintableFlightRow;
import de.windenshelter.flugbuch.dto.PrintableWinchLaunch;
import lombok.RequiredArgsConstructor;

/**
 * Renders a flight log excerpt as a PDF using the {@code flight-log-print.html}
 * Thymeleaf template. {@link #generateDailyPrint} is the original use (one
 * day, written to the print output directory as
 * {@code flugbuch-<yyyy-MM-dd>.pdf}, ticket #daily-print); {@link
 * #generateExportPdf} is the newer on-demand "Export Data" use (an
 * arbitrary date range, returned as bytes for a controller to stream back
 * to the browser instead of writing to disk).
 *
 * A day with zero flights still produces a PDF - just with the template's
 * empty-state message instead of a table - so there's always exactly one
 * file per day, which keeps the scheduler and any later archival tooling
 * simple (no "did today even generate anything?" branch to handle).
 */
@Service
@RequiredArgsConstructor
public class DailyFlightLogPrintService {

    private static final DateTimeFormatter DISPLAY_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final DateTimeFormatter DISPLAY_TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter FILE_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DISPLAY_TIMESTAMP = DateTimeFormatter.ofPattern("dd.MM.yyyy 'um' HH:mm");

    /** Exports from the data management page: compact table. The daily printouts use PrintCategory.template(). */
    static final String TABLE_TEMPLATE = "flight-log-print";

    private final FlightService flightService;
    private final TemplateEngine templateEngine;
    private final PrintProperties printProperties;

    /** One generated printout: which group, where the file is, how many flight rows it has. */
    public record GeneratedPrint(PrintCategory category, Path file, int flightCount) {
    }

    /**
     * Creates the day's printouts (ticket #68): one PDF per group that has at
     * least one flight - UL and hang glider/paraglider separately, or from
     * {@code print.combined-from} on one PDF with all flights in time order
     * (ticket #85). A day without flights produces nothing.
     */
    public List<GeneratedPrint> generateDailyPrints(LocalDate date) throws IOException {
        FlightSearchCriteria criteria = new FlightSearchCriteria();
        criteria.setDate(date);
        List<FlightLogEntryDto> flights = flightService.findAll(criteria, Pageable.unpaged()).getContent();

        Map<PrintCategory, List<FlightLogEntryDto>> byCategory = new EnumMap<>(PrintCategory.class);
        if (isCombined(date)) {
            if (!flights.isEmpty()) {
                byCategory.put(PrintCategory.ALL, flights.stream().sorted(IN_TIME_ORDER).toList());
            }
        } else {
            flights.forEach(f -> byCategory.computeIfAbsent(PrintCategory.of(f), c -> new ArrayList<>()).add(f));
        }

        Path outputDirectory = Path.of(printProperties.getOutputDirectory());
        Files.createDirectories(outputDirectory);

        List<GeneratedPrint> prints = new ArrayList<>();
        for (Map.Entry<PrintCategory, List<FlightLogEntryDto>> entry : byCategory.entrySet()) {
            PrintCategory category = entry.getKey();
            String subtitle = daySubtitle(date);
            List<PrintableFlightRow> rows = entry.getValue().stream().map(this::toRow).toList();
            String html = renderHtml(category.template(), category.title(), subtitle,
                    List.of(new PrintDay(subtitle, rows)));
            Path outputFile = outputDirectory.resolve(
                    "flugbuch-" + date.format(FILE_DATE) + "-" + category.fileSuffix() + ".pdf");
            try (OutputStream out = Files.newOutputStream(outputFile)) {
                renderPdf(html, out);
            }
            prints.add(new GeneratedPrint(category, outputFile, entry.getValue().size()));
        }
        return prints;
    }

    /** Start time first, flights without one (e.g. flight school imports) at the end of the day. */
    static final Comparator<FlightLogEntryDto> IN_TIME_ORDER = Comparator
            .comparing(FlightLogEntryDto::getDate, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(FlightLogEntryDto::getStartTime, Comparator.nullsLast(Comparator.<LocalTime>naturalOrder()));

    /** Whether this day is printed as one printout with all flights (ticket #85). */
    public boolean isCombined(LocalDate date) {
        LocalDate from = printProperties.getCombinedFrom();
        return from != null && !date.isBefore(from);
    }

    /** A printout over a period: the PDF plus how many flying days and flights it holds. */
    public record RangePrint(byte[] pdf, int dayCount, int flightCount) {
    }

    /**
     * One PDF of a group's flights between {@code from} and {@code to}, day by
     * day: every flying day starts on a new page with its own heading, days
     * without flights of this group are left out. Used to print a whole
     * season at once, e.g. after importing the Schleppkladde export.
     */
    public RangePrint generateRangePdf(LocalDate from, LocalDate to, PrintCategory category) throws IOException {
        FlightSearchCriteria criteria = new FlightSearchCriteria();
        criteria.setDateFrom(from);
        criteria.setDateTo(to);
        List<FlightLogEntryDto> flights = flightService.findAll(criteria, FlightExportService.EXPORT_SORT).getContent();

        Map<LocalDate, List<PrintableFlightRow>> byDay = new TreeMap<>();
        int flightCount = 0;
        for (FlightLogEntryDto flight : flights.stream().sorted(IN_TIME_ORDER).toList()) {
            if (category.includes(flight) && flight.getDate() != null) {
                byDay.computeIfAbsent(flight.getDate(), d -> new ArrayList<>()).add(toRow(flight));
                flightCount++;
            }
        }
        if (byDay.isEmpty()) {
            return new RangePrint(null, 0, 0);
        }

        List<PrintDay> days = byDay.entrySet().stream()
                .map(e -> new PrintDay(daySubtitle(e.getKey()), e.getValue()))
                .toList();
        String subtitle = from.format(DISPLAY_DATE) + " bis " + to.format(DISPLAY_DATE);
        String html = renderHtml(category.template(), category.title(), subtitle, days);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            renderPdf(html, out);
            return new RangePrint(out.toByteArray(), days.size(), flightCount);
        }
    }

    public byte[] generateExportPdf(FlightSearchCriteria criteria, String title, String subtitle) throws IOException {
        Page<FlightLogEntryDto> flights = flightService.findAll(criteria, FlightExportService.EXPORT_SORT);
        List<PrintableFlightRow> rows = flights.getContent().stream().map(this::toRow).toList();
        String html = renderHtml(TABLE_TEMPLATE, title, subtitle, List.of(new PrintDay(subtitle, rows)));

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            renderPdf(html, out);
            return out.toByteArray();
        }
    }

    private void renderPdf(String html, OutputStream out) throws IOException {
        PdfRendererBuilder builder = new PdfRendererBuilder();
        builder.useFastMode();
        // No external resources (images, CSS files) are referenced by the
        // template, so there's nothing for a base URI to resolve - an
        // empty string is the safe choice OpenHTMLtoPDF expects here.
        builder.withHtmlContent(html, "");
        builder.toStream(out);
        builder.run();
    }

    private static String daySubtitle(LocalDate date) {
        return date.format(DISPLAY_DATE) + " - Altes Lager (EDPU)";
    }

    /**
     * "days" drives the daily layouts (one block per day); "rows" is every row
     * of all days together, for the export table and the footer count.
     */
    private String renderHtml(String template, String title, String subtitle, List<PrintDay> days) {
        Context context = new Context();
        context.setVariable("title", title);
        context.setVariable("subtitle", subtitle);
        context.setVariable("days", days);
        context.setVariable("rows", days.stream().flatMap(d -> d.getRows().stream()).toList());
        context.setVariable("generatedAt", "Erstellt am " + LocalDateTime.now().format(DISPLAY_TIMESTAMP));
        return templateEngine.process(template, context);
    }

    private PrintableFlightRow toRow(FlightLogEntryDto dto) {
        return new PrintableFlightRow(
                formatTimeRange(dto.getStartTime(), dto.getLandingTime()),
                nullSafe(dto.getAircraftType()),
                nullSafe(dto.getRegistration()),
                nullSafe(dto.getPilot()),
                dto.getGuests() == null ? "-" : String.valueOf(dto.getGuests()),
                nullSafe(dto.getFlightType()),
                formatRoute(dto.getDepartureAirfield(), dto.getDestinationAirfield()),
                nullSafe(dto.getFlightDirector()),
                nullSafe(dto.getTowedAircraft()),
                dto.getTowHeight() == null ? "-" : String.valueOf(dto.getTowHeight()),
                dto.getAmount() == null ? "-" : String.format("%.2f", dto.getAmount()),
                nullSafe(dto.getRemarks()),
                dto.getFlightCount() == null ? "-" : String.valueOf(dto.getFlightCount()),
                toWinchLaunch(dto)
        );
    }

    /** Club winch launch from the Schleppkladde (ticket #88): it has a Schleppkladde ID. */
    private PrintableWinchLaunch toWinchLaunch(FlightLogEntryDto dto) {
        if (dto.getSchleppkladdeId() == null) {
            return null;
        }
        return new PrintableWinchLaunch(
                String.valueOf(dto.getSchleppkladdeId()),
                dto.getStartTime() == null ? "-" : dto.getStartTime().format(DISPLAY_TIME),
                numberLabel(dto.getPilotNumber()),
                nullSafe(dto.getFlightProfile()),
                numberLabel(dto.getFlightProfileId()),
                nullSafe(dto.getFlightType()),
                nullSafe(dto.getTowedAircraft()),
                nullSafe(dto.getWinchDriver()),
                numberLabel(dto.getWinchDriverNumber()),
                nullSafe(dto.getLaunchDirector()),
                numberLabel(dto.getLaunchDirectorNumber()),
                nullSafe(dto.getLaunchExtra()));
    }

    private static String numberLabel(Integer number) {
        return number == null ? "" : "Nr. " + number;
    }

    private String formatTimeRange(LocalTime startTime, LocalTime landingTime) {
        // Plain ASCII "-" rather than an en dash / arrow glyph: OpenHTMLtoPDF's
        // default (non-embedded) base fonts don't have glyphs for those, so
        // using them here risks missing/garbled characters in the PDF.
        String start = startTime == null ? "-" : startTime.format(DISPLAY_TIME);
        if (landingTime == null) {
            // The Schleppkladde records launches only: show the start time alone.
            return start;
        }
        return start + " - " + landingTime.format(DISPLAY_TIME);
    }

    private String formatRoute(String departureAirfield, String destinationAirfield) {
        return nullSafe(departureAirfield) + " -> " + nullSafe(destinationAirfield);
    }

    private String nullSafe(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }
}
