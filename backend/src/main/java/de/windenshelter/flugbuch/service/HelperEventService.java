package de.windenshelter.flugbuch.service;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import de.windenshelter.flugbuch.dto.HelperDayCoverageDto;
import de.windenshelter.flugbuch.dto.HelperEventDto;
import de.windenshelter.flugbuch.dto.HelperEventRequest;
import de.windenshelter.flugbuch.model.Helper;
import de.windenshelter.flugbuch.model.HelperAvailability;
import de.windenshelter.flugbuch.model.HelperEvent;
import de.windenshelter.flugbuch.model.HelperEventStatus;
import de.windenshelter.flugbuch.repository.HelperAvailabilityRepository;
import de.windenshelter.flugbuch.repository.HelperEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

/**
 * Helper events maintained by the ORGANIZER role (ticket #66): create,
 * change, delete, plus the per-day coverage overview and the CSV export.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HelperEventService {

    private static final DateTimeFormatter CSV_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private final HelperEventRepository eventRepository;
    private final HelperAvailabilityRepository availabilityRepository;

    @Setter
    private Clock clock = Clock.systemDefaultZone();

    LocalDate today() {
        return LocalDate.now(clock);
    }

    /** All events, for organizers. */
    @Transactional(readOnly = true)
    public List<HelperEventDto> listAll() {
        return eventRepository.findAllByOrderByFirstDayAsc().stream().map(this::toDto).toList();
    }

    /** Events helpers can sign up for today (public). */
    @Transactional(readOnly = true)
    public List<HelperEventDto> listOpen() {
        LocalDate today = today();
        return eventRepository.findByStatusInOrderByFirstDayAsc(List.of(HelperEventStatus.OPEN)).stream()
                .filter(e -> e.acceptsRegistrations(today))
                .map(this::toDto)
                .toList();
    }

    @Transactional
    public HelperEventDto create(HelperEventRequest request) {
        validate(request);
        HelperEvent event = new HelperEvent();
        apply(event, request);
        return toDto(eventRepository.save(event));
    }

    /**
     * Changes an event. If its days are narrowed, availabilities that now lie
     * outside the event are removed - a helper cannot be booked for a day the
     * event no longer has.
     */
    @Transactional
    public HelperEventDto update(Long id, HelperEventRequest request) {
        validate(request);
        HelperEvent event = getOrThrow(id);
        apply(event, request);
        List<HelperAvailability> outside = availabilityRepository.findByEventOrderByDayAsc(event).stream()
                .filter(a -> !event.contains(a.getDay()))
                .toList();
        if (!outside.isEmpty()) {
            log.info("Event {} narrowed: removing {} availabilities outside {}-{}",
                    event.getName(), outside.size(), event.getFirstDay(), event.getLastDay());
            outside.forEach(a -> a.getHelper().getAvailabilities().remove(a));
            availabilityRepository.deleteAll(outside);
        }
        return toDto(eventRepository.save(event));
    }

    /** Only empty events can be deleted; events with sign-ups are archived instead. */
    @Transactional
    public void delete(Long id) {
        HelperEvent event = getOrThrow(id);
        if (availabilityRepository.countByEvent(event) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Event has sign-ups - archive it instead of deleting it");
        }
        eventRepository.delete(event);
    }

    /** One entry per day of the event, including days nobody signed up for. */
    @Transactional(readOnly = true)
    public List<HelperDayCoverageDto> coverage(Long id) {
        HelperEvent event = getOrThrow(id);
        Map<LocalDate, List<String>> byDay = new TreeMap<>();
        for (LocalDate d = event.getFirstDay(); !d.isAfter(event.getLastDay()); d = d.plusDays(1)) {
            byDay.put(d, new ArrayList<>());
        }
        for (HelperAvailability a : availabilityRepository.findByEventOrderByDayAsc(event)) {
            List<String> helpers = byDay.get(a.getDay());
            if (helpers != null) {
                helpers.add(label(a.getHelper()));
            }
        }
        return byDay.entrySet().stream()
                .map(e -> HelperDayCoverageDto.builder()
                        .date(e.getKey())
                        .helperCount(e.getValue().size())
                        .helpers(e.getValue().stream().sorted().toList())
                        .build())
                .toList();
    }

    /** CSV for Excel: UTF-8 with BOM, ';' separated, one line per helper and day. */
    @Transactional(readOnly = true)
    public byte[] exportCsv(Long id) {
        HelperEvent event = getOrThrow(id);
        StringBuilder csv = new StringBuilder("\uFEFF");
        csv.append("Datum;Vorname;Nachname;Telefon;E-Mail;Skills\r\n");
        availabilityRepository.findByEventOrderByDayAsc(event).stream()
                .sorted(Comparator.comparing(HelperAvailability::getDay)
                        .thenComparing(a -> a.getHelper().getLastName())
                        .thenComparing(a -> a.getHelper().getFirstName()))
                .forEach(a -> {
                    Helper h = a.getHelper();
                    csv.append(String.join(";",
                            a.getDay().format(CSV_DATE),
                            cell(h.getFirstName()), cell(h.getLastName()), cell(h.getPhone()),
                            cell(h.getEmail()), cell(h.getSkills()))).append("\r\n");
                });
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    HelperEvent getOrThrow(Long id) {
        return eventRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Event " + id + " not found"));
    }

    HelperEventDto toDto(HelperEvent event) {
        return HelperEventDto.builder()
                .id(event.getId())
                .name(event.getName())
                .firstDay(event.getFirstDay())
                .lastDay(event.getLastDay())
                .registrationDeadline(event.getRegistrationDeadline())
                .status(event.getStatus())
                .description(event.getDescription())
                .registrationOpen(event.acceptsRegistrations(today()))
                .build();
    }

    private static void validate(HelperEventRequest request) {
        if (request.getLastDay().isBefore(request.getFirstDay())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The last day must not be before the first day");
        }
        if (request.getRegistrationDeadline() != null && request.getRegistrationDeadline().isAfter(request.getLastDay())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The registration deadline must not be after the last day");
        }
        if (request.getFirstDay().plusDays(60).isBefore(request.getLastDay())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An event may last at most 60 days");
        }
    }

    private static void apply(HelperEvent event, HelperEventRequest request) {
        event.setName(request.getName().trim());
        event.setFirstDay(request.getFirstDay());
        event.setLastDay(request.getLastDay());
        event.setRegistrationDeadline(request.getRegistrationDeadline());
        event.setStatus(request.getStatus());
        event.setDescription(request.getDescription());
    }

    private static String label(Helper helper) {
        String skills = helper.getSkills();
        return skills == null || skills.isBlank() ? helper.getFirstName() : helper.getFirstName() + " (" + skills + ")";
    }

    /** "=..." and "@..." always, "+"/"-" only if not followed by a digit (keeps "+49 ..." phone numbers). */
    private static boolean isFormula(String v) {
        if (v.isEmpty()) {
            return false;
        }
        char first = v.charAt(0);
        if (first == '=' || first == '@') {
            return true;
        }
        return (first == '+' || first == '-') && (v.length() == 1 || !Character.isDigit(v.charAt(1)));
    }

    /** Quotes a CSV cell when needed and neutralises spreadsheet formulas. */
    static String cell(String value) {
        if (value == null) {
            return "";
        }
        String v = value;
        if (isFormula(v)) {
            v = "'" + v;
        }
        if (v.contains(";") || v.contains("\"") || v.contains("\n") || v.contains("\r")) {
            v = "\"" + v.replace("\"", "\"\"") + "\"";
        }
        return v;
    }
}
