package de.windenshelter.flugbuch.service;

import static de.windenshelter.flugbuch.service.support.CsvLineParser.splitLine;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.windenshelter.flugbuch.dto.ImportResultDto;
import de.windenshelter.flugbuch.model.StagingMainFlightLog;
import de.windenshelter.flugbuch.repository.MainFlightLogStagingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Imports the Schleppkladde export - every winch launch of the club as one
 * CSV row - into the flight log (ticket #81).
 *
 * Process:
 * 1. Columns are found by their header name, so the export may gain or
 *    reorder columns without breaking the import.
 * 2. Each row becomes one flight: time from "Startzeitpunkt", device from
 *    "Fluggerät" or else "Flugprofil" (without "Altbestand: "), winch as
 *    towing device. The club launch data (ticket #88) is kept in its own
 *    fields for the printout: pilot no., winch driver and no., launch
 *    director and no., "Zusatz", flight profile and its ID. A tandem profile
 *    counts one passenger. Winch launches of hang gliders and paragliders
 *    need no flight director and no landing time.
 * 3. A row is skipped when its Schleppkladde ID is already stored, or when a
 *    flight of the same day, start time and pilot came from another source
 *    (e.g. the daily FTP import). Uploading the same file twice changes nothing.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SchleppkladdeImportService {

    private static final char SEPARATOR = ';';
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");
    private static final String LEGACY_PREFIX = "Altbestand:";

    static final String COL_ID = "ID";
    static final String COL_START = "Startzeitpunkt";
    static final String COL_LANDING = "Landezeit";
    static final String COL_PILOT = "Pilot";
    static final String COL_PILOT_NO = "Piloten-Nr";
    static final String COL_WINCH_DRIVER_NO = "Windenfahrer-Nr";
    static final String COL_LAUNCH_DIRECTOR_NO = "Startleiter-Nr";
    static final String COL_PROFILE_ID = "Flugprofil-ID";
    static final String COL_WINCH_DRIVER = "Windenfahrer";
    static final String COL_LAUNCH_DIRECTOR = "Startleiter";
    static final String COL_WINCH = "Winde";
    static final String COL_EXTRA = "Zusatz";
    static final String COL_LAUNCH_TYPE = "Schleppart";
    static final String COL_PROFILE = "Flugprofil";
    static final String COL_DEVICE = "Fluggerät";
    static final String COL_RELEASE_HEIGHT = "Klinkhöhe (m)";
    static final String COL_PRICE = "Preis bei Start (EUR)";

    private final MainFlightLogStagingRepository repository;

    /**
     * Whether a file is a Schleppkladde export: its header has the columns
     * "ID" and "Startzeitpunkt". Used by the FTP import to pick the importer.
     */
    public static boolean isSchleppkladdeExport(java.nio.file.Path file) throws IOException {
        try (BufferedReader reader = java.nio.file.Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            String header = reader.readLine();
            if (header == null) {
                return false;
            }
            List<String> names = splitLine(header.replace("\uFEFF", ""), SEPARATOR).stream().map(String::trim).toList();
            return names.contains(COL_ID) && names.contains(COL_START);
        }
    }

    /** Reads the file and stores the new launches. */
    @Transactional
    public ImportResultDto importFile(InputStream csv) {
        List<StagingMainFlightLog> parsed = parse(csv);
        return store(parsed);
    }

    List<StagingMainFlightLog> parse(InputStream csv) {
        Objects.requireNonNull(csv, "InputStream must not be null");
        List<StagingMainFlightLog> flights = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(csv, StandardCharsets.UTF_8))) {
            Map<String, Integer> columns = null;
            String line;
            int lineNumber = 0;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                if (line.isBlank()) {
                    continue;
                }
                if (columns == null) {
                    columns = readHeader(line);
                    continue;
                }
                flights.add(toFlight(new Row(splitLine(line, SEPARATOR), columns, lineNumber)));
            }
            if (columns == null) {
                throw new SchleppbetriebImportException("The file is empty.");
            }
        } catch (IOException e) {
            throw new SchleppbetriebImportException("The Schleppkladde file could not be read", e);
        }
        log.info("Schleppkladde import: {} launches read.", flights.size());
        return flights;
    }

    private static Map<String, Integer> readHeader(String line) {
        // The export starts with a UTF-8 byte order mark.
        List<String> names = splitLine(line.replace("\uFEFF", ""), SEPARATOR);
        Map<String, Integer> columns = new HashMap<>();
        for (int i = 0; i < names.size(); i++) {
            columns.putIfAbsent(names.get(i).trim(), i);
        }
        for (String required : List.of(COL_ID, COL_START, COL_PILOT)) {
            if (!columns.containsKey(required)) {
                throw new SchleppbetriebImportException(
                        "This is not a Schleppkladde export: column \"" + required + "\" is missing.");
            }
        }
        return columns;
    }

    private StagingMainFlightLog toFlight(Row row) {
        LocalDateTime start = row.dateTime(COL_START);
        if (start == null) {
            throw new SchleppbetriebImportException("Line " + row.lineNumber + ": no start time.");
        }
        String profile = row.text(COL_PROFILE);
        if (profile != null && profile.startsWith(LEGACY_PREFIX)) {
            profile = profile.substring(LEGACY_PREFIX.length()).trim();
        }
        String device = row.text(COL_DEVICE) != null ? row.text(COL_DEVICE) : profile;
        boolean tandem = profile != null && profile.toLowerCase(Locale.ROOT).contains("tandem");

        return StagingMainFlightLog.builder()
                .externalId(row.integer(COL_ID))
                .datum(start.toLocalDate())
                .startzeit(start.toLocalTime())
                .landezeit(row.time(COL_LANDING))
                .muster(device)
                .pilot(row.text(COL_PILOT))
                .gaeste(tandem ? 1 : 0)
                .flugart(row.text(COL_LAUNCH_TYPE))
                .geschleppter(row.text(COL_WINCH))
                .schleppHoehe(row.integer(COL_RELEASE_HEIGHT))
                .betrag(row.decimal(COL_PRICE))
                .flugAnzahl(1)
                .pilotNr(number(row.integer(COL_PILOT_NO)))
                .windenfahrer(row.text(COL_WINCH_DRIVER))
                .windenfahrerNr(number(row.integer(COL_WINCH_DRIVER_NO)))
                .startleiter(row.text(COL_LAUNCH_DIRECTOR))
                .startleiterNr(number(row.integer(COL_LAUNCH_DIRECTOR_NO)))
                .zusatz(row.text(COL_EXTRA))
                .flugprofil(profile)
                .flugprofilId(number(row.integer(COL_PROFILE_ID)))
                .build();
    }

    /** The export writes 0 where nobody is entered (e.g. no launch director). */
    private static Integer number(Integer value) {
        return value == null || value == 0 ? null : value;
    }

    ImportResultDto store(List<StagingMainFlightLog> flights) {
        Set<Integer> knownIds = new HashSet<>();
        List<Integer> ids = flights.stream().map(StagingMainFlightLog::getExternalId).filter(Objects::nonNull).toList();
        for (int i = 0; i < ids.size(); i += 1000) {
            knownIds.addAll(repository.findExistingExternalIds(ids.subList(i, Math.min(i + 1000, ids.size()))));
        }

        Set<LocalDate> days = flights.stream().map(StagingMainFlightLog::getDatum).collect(Collectors.toSet());
        Set<LaunchKey> knownLaunches = new HashSet<>();
        List<LocalDate> dayList = new ArrayList<>(days);
        for (int i = 0; i < dayList.size(); i += 500) {
            // Only flights from other sources (no Schleppkladde ID) count here:
            // two rows of the export with their own IDs stay two launches.
            repository.findByDatumIn(dayList.subList(i, Math.min(i + 500, dayList.size()))).stream()
                    .filter(f -> f.getExternalId() == null)
                    .forEach(f -> knownLaunches.add(LaunchKey.of(f)));
        }

        List<StagingMainFlightLog> fresh = new ArrayList<>();
        int skipped = 0;
        for (StagingMainFlightLog flight : flights) {
            boolean knownId = flight.getExternalId() != null && !knownIds.add(flight.getExternalId());
            if (knownId || knownLaunches.contains(LaunchKey.of(flight))) {
                skipped++;
            } else {
                fresh.add(flight);
            }
        }
        repository.saveAll(fresh);
        log.info("Schleppkladde import: {} stored, {} already known.", fresh.size(), skipped);
        return ImportResultDto.builder().imported(fresh.size()).skipped(skipped).build();
    }

    /** The same launch from any source: day, start time and pilot (ignoring case and spaces). */
    private record LaunchKey(LocalDate date, LocalTime start, String pilot) {
        static LaunchKey of(StagingMainFlightLog f) {
            String pilot = f.getPilot() == null ? "" : f.getPilot().trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
            return new LaunchKey(f.getDatum(), f.getStartzeit(), pilot);
        }
    }

    /** One data line with access to its fields by column name. */
    private record Row(List<String> fields, Map<String, Integer> columns, int lineNumber) {

        String text(String column) {
            Integer index = columns.get(column);
            if (index == null || index >= fields.size()) {
                return null;
            }
            String value = fields.get(index).trim();
            return value.isEmpty() ? null : value;
        }

        Integer integer(String column) {
            String value = text(column);
            if (value == null) {
                return null;
            }
            try {
                return Integer.valueOf(value);
            } catch (NumberFormatException e) {
                throw new SchleppbetriebImportException(
                        "Line " + lineNumber + ": \"" + value + "\" in column " + column + " is not a number.");
            }
        }

        Double decimal(String column) {
            String value = text(column);
            if (value == null) {
                return null;
            }
            try {
                return Double.valueOf(value.replace(',', '.'));
            } catch (NumberFormatException e) {
                throw new SchleppbetriebImportException(
                        "Line " + lineNumber + ": \"" + value + "\" in column " + column + " is not an amount.");
            }
        }

        LocalDateTime dateTime(String column) {
            String value = text(column);
            if (value == null) {
                return null;
            }
            try {
                return LocalDateTime.parse(value, TIMESTAMP);
            } catch (DateTimeParseException e) {
                throw new SchleppbetriebImportException(
                        "Line " + lineNumber + ": \"" + value + "\" in column " + column + " is not a date and time.");
            }
        }

        /** Landing time: either "HH:mm" or a full timestamp; only the time is kept. */
        LocalTime time(String column) {
            String value = text(column);
            if (value == null) {
                return null;
            }
            try {
                return value.length() > 5 ? LocalDateTime.parse(value, TIMESTAMP).toLocalTime() : LocalTime.parse(value);
            } catch (DateTimeParseException e) {
                throw new SchleppbetriebImportException(
                        "Line " + lineNumber + ": \"" + value + "\" in column " + column + " is not a time.");
            }
        }
    }
}
