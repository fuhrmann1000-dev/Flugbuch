package de.windenshelter.flugbuch.service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import de.windenshelter.flugbuch.configuration.mail.HelperConfirmationProperties;
import de.windenshelter.flugbuch.dto.HelperAdminDto;
import de.windenshelter.flugbuch.dto.HelperEventDaysDto;
import de.windenshelter.flugbuch.dto.HelperPublicDto;
import de.windenshelter.flugbuch.dto.HelperRegistrationRequest;
import de.windenshelter.flugbuch.model.Helper;
import de.windenshelter.flugbuch.model.HelperAvailability;
import de.windenshelter.flugbuch.model.HelperConfirmationToken;
import de.windenshelter.flugbuch.model.HelperEvent;
import de.windenshelter.flugbuch.model.HelperEventStatus;
import de.windenshelter.flugbuch.model.RequestedHelperDay;
import de.windenshelter.flugbuch.repository.HelperConfirmationTokenRepository;
import de.windenshelter.flugbuch.repository.HelperEventRepository;
import de.windenshelter.flugbuch.repository.HelperRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Business logic behind the public helper sign-up (tickets #54, #66).
 *
 * Process:
 * <ol>
 *   <li>The visitor picks one or more open events and ticks the days per event.</li>
 *   <li>The submission is checked (event open, before the deadline, days inside
 *       the event) and stored on a {@link HelperConfirmationToken}; a
 *       confirmation link goes out by mail. Nothing in {@link Helper} changes yet.</li>
 *   <li>Clicking the link creates or updates the helper (one row per email) and
 *       replaces the days of exactly the events in the submission. Days at other
 *       events stay as they are; an event with no days withdraws the helper.</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HelperService {

    private static final List<HelperEventStatus> PUBLIC_STATUSES = List.of(HelperEventStatus.OPEN, HelperEventStatus.CLOSED);

    private final HelperRepository helperRepository;
    private final HelperConfirmationTokenRepository tokenRepository;
    private final HelperEventRepository eventRepository;
    private final HelperConfirmationMailService mailService;
    private final HelperConfirmationProperties helperConfirmationProperties;
    private final HelperEventService helperEventService;

    @Transactional
    public void submitRegistration(HelperRegistrationRequest request) {
        LocalDate today = helperEventService.today();
        Set<Long> eventIds = new HashSet<>();
        Set<RequestedHelperDay> requestedDays = new HashSet<>();
        for (HelperEventDaysDto entry : request.getEvents()) {
            if (!eventIds.add(entry.getEventId())) {
                throw badRequest("Event " + entry.getEventId() + " is listed twice");
            }
            HelperEvent event = eventRepository.findById(entry.getEventId())
                    .orElseThrow(() -> badRequest("Unknown event " + entry.getEventId()));
            if (!event.acceptsRegistrations(today)) {
                throw badRequest("Sign-up for \"" + event.getName() + "\" is closed");
            }
            for (LocalDate date : entry.getDates()) {
                if (date == null || !event.contains(date)) {
                    throw badRequest(date + " is not a day of \"" + event.getName() + "\"");
                }
                requestedDays.add(new RequestedHelperDay(event.getId(), date));
            }
        }

        boolean isUpdate = helperRepository.findByEmail(request.getEmail()).isPresent();
        if (!isUpdate && requestedDays.isEmpty()) {
            throw badRequest("Please pick at least one day");
        }

        HelperConfirmationToken pendingToken = HelperConfirmationToken.builder()
                .token(UUID.randomUUID().toString())
                .expiresAt(Instant.now().plus(Duration.ofMinutes(helperConfirmationProperties.getTokenExpirationMinutes())))
                .firstName(request.getFirstName())
                .lastName(request.getLastName())
                .phone(request.getPhone())
                .email(request.getEmail())
                .skills(request.getSkills())
                .eventIds(eventIds)
                .requestedDays(requestedDays)
                .build();
        tokenRepository.save(pendingToken);

        try {
            if (isUpdate) {
                mailService.sendUpdateConfirmation(pendingToken);
            } else {
                mailService.sendCreateConfirmation(pendingToken);
            }
        } catch (MailException e) {
            log.error("Failed to send helper confirmation email to {}: {}", pendingToken.getEmail(), e.getMessage(), e);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Could not send the confirmation email, please try again later");
        }
    }

    /** Redeems a confirmation link: creates or updates the helper and its days. */
    @Transactional
    public void confirm(String token) {
        HelperConfirmationToken pendingToken = tokenRepository.findByToken(token)
                .filter(t -> !t.isUsed())
                .filter(t -> t.getExpiresAt().isAfter(Instant.now()))
                .orElseThrow(() -> badRequest("Invalid or expired confirmation link"));

        Helper helper = helperRepository.findByEmail(pendingToken.getEmail()).orElseGet(Helper::new);
        helper.setFirstName(pendingToken.getFirstName());
        helper.setLastName(pendingToken.getLastName());
        helper.setPhone(pendingToken.getPhone());
        helper.setEmail(pendingToken.getEmail());
        helper.setSkills(pendingToken.getSkills());

        Set<Long> changedEvents = pendingToken.getEventIds();
        helper.getAvailabilities().removeIf(a -> changedEvents.contains(a.getEvent().getId()));
        // Flush the removals first, so re-adding the same day does not hit the unique key.
        helperRepository.saveAndFlush(helper);

        Map<Long, Optional<HelperEvent>> events = new LinkedHashMap<>();
        for (RequestedHelperDay day : pendingToken.getRequestedDays()) {
            Optional<HelperEvent> event = events.computeIfAbsent(day.getEventId(), eventRepository::findById);
            event.filter(e -> e.contains(day.getDay())).ifPresent(e -> helper.getAvailabilities().add(
                    HelperAvailability.builder().helper(helper).event(e).day(day.getDay()).build()));
        }
        helperRepository.save(helper);

        pendingToken.setUsed(true);
        tokenRepository.save(pendingToken);
    }

    /** Reduced view without contact details: only helpers at open or closed (not draft/archived) events. */
    @Transactional(readOnly = true)
    public List<HelperPublicDto> getPublicList() {
        Predicate<HelperAvailability> visible = a -> PUBLIC_STATUSES.contains(a.getEvent().getStatus());
        return helperRepository.findAll().stream()
                .map(h -> HelperPublicDto.builder()
                        .firstName(h.getFirstName())
                        .skills(h.getSkills())
                        .events(groupByEvent(h, visible))
                        .build())
                .filter(dto -> !dto.getEvents().isEmpty())
                .sorted(Comparator.comparing(HelperPublicDto::getFirstName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** Full records for organizers; with {@code eventId} only helpers of that event. */
    @Transactional(readOnly = true)
    public List<HelperAdminDto> getAdminList(Long eventId) {
        Predicate<HelperAvailability> filter = eventId == null ? a -> true : a -> eventId.equals(a.getEvent().getId());
        return helperRepository.findAll().stream()
                .map(h -> HelperAdminDto.builder()
                        .id(h.getId())
                        .firstName(h.getFirstName())
                        .lastName(h.getLastName())
                        .phone(h.getPhone())
                        .email(h.getEmail())
                        .skills(h.getSkills())
                        .events(groupByEvent(h, filter))
                        .build())
                .filter(dto -> eventId == null || !dto.getEvents().isEmpty())
                .sorted(Comparator.comparing(HelperAdminDto::getLastName, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(HelperAdminDto::getFirstName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    @Transactional
    public void delete(Long id) {
        Helper helper = helperRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Helper " + id + " not found"));
        helperRepository.delete(helper);
    }

    private static List<HelperEventDaysDto> groupByEvent(Helper helper, Predicate<HelperAvailability> filter) {
        Map<HelperEvent, List<LocalDate>> byEvent = new java.util.TreeMap<>(
                Comparator.comparing(HelperEvent::getFirstDay).thenComparing(HelperEvent::getId));
        helper.getAvailabilities().stream().filter(filter)
                .forEach(a -> byEvent.computeIfAbsent(a.getEvent(), e -> new ArrayList<>()).add(a.getDay()));
        return byEvent.entrySet().stream()
                .map(e -> HelperEventDaysDto.builder()
                        .eventId(e.getKey().getId())
                        .eventName(e.getKey().getName())
                        .dates(e.getValue().stream().sorted().toList())
                        .build())
                .toList();
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
