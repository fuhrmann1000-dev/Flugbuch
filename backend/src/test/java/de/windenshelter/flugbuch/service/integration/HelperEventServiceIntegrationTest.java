package de.windenshelter.flugbuch.service.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import de.windenshelter.flugbuch.dto.HelperDayCoverageDto;
import de.windenshelter.flugbuch.dto.HelperEventDto;
import de.windenshelter.flugbuch.dto.HelperEventRequest;
import de.windenshelter.flugbuch.model.Helper;
import de.windenshelter.flugbuch.model.HelperAvailability;
import de.windenshelter.flugbuch.model.HelperEvent;
import de.windenshelter.flugbuch.model.HelperEventStatus;
import de.windenshelter.flugbuch.repository.HelperAvailabilityRepository;
import de.windenshelter.flugbuch.repository.HelperEventRepository;
import de.windenshelter.flugbuch.repository.HelperRepository;
import de.windenshelter.flugbuch.service.HelperEventService;
import de.windenshelter.flugbuch.service.HelperRetentionScheduler;

/** Events, coverage, CSV export and the retention job against H2 (ticket #66). */
@SpringBootTest
@Transactional
class HelperEventServiceIntegrationTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 5, 1);
    private static final ZoneId UTC = ZoneId.of("UTC");

    @Autowired
    private HelperEventService service;
    @Autowired
    private HelperRetentionScheduler retentionScheduler;
    @Autowired
    private HelperEventRepository eventRepository;
    @Autowired
    private HelperRepository helperRepository;
    @Autowired
    private HelperAvailabilityRepository availabilityRepository;

    @BeforeEach
    void setUp() {
        service.setClock(Clock.fixed(TODAY.atStartOfDay(UTC).toInstant(), UTC));
    }

    @AfterEach
    void resetClock() {
        service.setClock(Clock.systemDefaultZone());
        retentionScheduler.setClock(Clock.systemDefaultZone());
    }

    private static HelperEventRequest request(String name, LocalDate first, LocalDate last, HelperEventStatus status) {
        HelperEventRequest r = new HelperEventRequest();
        r.setName("  " + name + " ");
        r.setFirstDay(first);
        r.setLastDay(last);
        r.setStatus(status);
        return r;
    }

    private Helper helperAt(HelperEvent event, String firstName, String skills, LocalDate... dates) {
        Helper helper = Helper.builder().firstName(firstName).lastName("Muster").phone("+49 30 1")
                .email(firstName.toLowerCase() + "@example.org").skills(skills).build();
        for (LocalDate d : dates) {
            helper.getAvailabilities().add(HelperAvailability.builder().helper(helper).event(event).day(d).build());
        }
        return helperRepository.saveAndFlush(helper);
    }

    @Test
    void seededEvents_existAfterStartup() {
        assertThat(eventRepository.findAll()).extracting(HelperEvent::getName)
                .contains("Flatlands HG 2027", "GS Flatlands Altes Lager 2027");
    }

    @Test
    void create_listOpen_andDeadline() {
        HelperEventDto open = service.create(request("Offen", LocalDate.of(2027, 7, 1), LocalDate.of(2027, 7, 3),
                HelperEventStatus.OPEN));
        HelperEventRequest pastDeadline = request("Schluss", LocalDate.of(2027, 7, 1), LocalDate.of(2027, 7, 3),
                HelperEventStatus.OPEN);
        pastDeadline.setRegistrationDeadline(TODAY.minusDays(1));
        service.create(pastDeadline);
        service.create(request("Entwurf", LocalDate.of(2027, 7, 1), LocalDate.of(2027, 7, 3), HelperEventStatus.DRAFT));

        assertThat(open.getName()).isEqualTo("Offen");
        assertThat(open.isRegistrationOpen()).isTrue();
        List<String> openNames = service.listOpen().stream().map(HelperEventDto::getName).toList();
        assertThat(openNames).contains("Offen").doesNotContain("Schluss", "Entwurf");
        assertThat(service.listAll()).extracting(HelperEventDto::getName).contains("Offen", "Schluss", "Entwurf");
    }

    @Test
    void invalidDates_areRejected() {
        assertThatThrownBy(() -> service.create(request("x", LocalDate.of(2027, 7, 3), LocalDate.of(2027, 7, 1),
                HelperEventStatus.OPEN))).hasMessageContaining("last day");
        HelperEventRequest late = request("x", LocalDate.of(2027, 7, 1), LocalDate.of(2027, 7, 3), HelperEventStatus.OPEN);
        late.setRegistrationDeadline(LocalDate.of(2027, 7, 4));
        assertThatThrownBy(() -> service.create(late)).hasMessageContaining("deadline");
        assertThatThrownBy(() -> service.create(request("x", LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31),
                HelperEventStatus.OPEN))).hasMessageContaining("60 days");
    }

    @Test
    void update_narrowingRemovesDaysOutside() {
        HelperEventDto dto = service.create(request("Ev", LocalDate.of(2027, 7, 1), LocalDate.of(2027, 7, 5),
                HelperEventStatus.OPEN));
        HelperEvent event = eventRepository.findById(dto.getId()).orElseThrow();
        helperAt(event, "Anna", null, LocalDate.of(2027, 7, 1), LocalDate.of(2027, 7, 5));

        service.update(dto.getId(), request("Ev neu", LocalDate.of(2027, 7, 2), LocalDate.of(2027, 7, 5),
                HelperEventStatus.CLOSED));

        assertThat(availabilityRepository.findByEventOrderByDayAsc(event)).extracting(HelperAvailability::getDay)
                .containsExactly(LocalDate.of(2027, 7, 5));
        assertThat(eventRepository.findById(dto.getId()).orElseThrow().getName()).isEqualTo("Ev neu");
    }

    @Test
    void coverage_listsEveryDay_withHelpersAndSkills() {
        HelperEventDto dto = service.create(request("Cov", LocalDate.of(2027, 7, 1), LocalDate.of(2027, 7, 3),
                HelperEventStatus.OPEN));
        HelperEvent event = eventRepository.findById(dto.getId()).orElseThrow();
        helperAt(event, "Zoe", "Funk", LocalDate.of(2027, 7, 1));
        helperAt(event, "Anna", "", LocalDate.of(2027, 7, 1), LocalDate.of(2027, 7, 3));

        List<HelperDayCoverageDto> coverage = service.coverage(dto.getId());

        assertThat(coverage).extracting(HelperDayCoverageDto::getHelperCount).containsExactly(2, 0, 1);
        assertThat(coverage.getFirst().getHelpers()).containsExactly("Anna", "Zoe (Funk)");
    }

    @Test
    void exportCsv_quotesAndNeutralisesFormulas() {
        HelperEventDto dto = service.create(request("Csv", LocalDate.of(2027, 7, 1), LocalDate.of(2027, 7, 1),
                HelperEventStatus.OPEN));
        HelperEvent event = eventRepository.findById(dto.getId()).orElseThrow();
        helperAt(event, "Bob", "=HYPERLINK(1);\"x\"", LocalDate.of(2027, 7, 1));

        String csv = new String(service.exportCsv(dto.getId()), StandardCharsets.UTF_8);

        assertThat(csv).startsWith("\uFEFFDatum;Vorname;Nachname;Telefon;E-Mail;Skills\r\n");
        assertThat(csv).contains("01.07.2027;Bob;Muster;+49 30 1;bob@example.org;\"'=HYPERLINK(1);\"\"x\"\"\"");
    }

    @Test
    void delete_onlyWithoutSignUps() {
        HelperEventDto empty = service.create(request("Leer", LocalDate.of(2027, 7, 1), LocalDate.of(2027, 7, 1),
                HelperEventStatus.DRAFT));
        HelperEventDto used = service.create(request("Voll", LocalDate.of(2027, 7, 1), LocalDate.of(2027, 7, 1),
                HelperEventStatus.OPEN));
        helperAt(eventRepository.findById(used.getId()).orElseThrow(), "Carl", null, LocalDate.of(2027, 7, 1));

        service.delete(empty.getId());

        assertThat(eventRepository.findById(empty.getId())).isEmpty();
        assertThatThrownBy(() -> service.delete(used.getId())).hasMessageContaining("archive");
        assertThatThrownBy(() -> service.coverage(987_654L)).hasMessageContaining("not found");
    }

    @Test
    void retention_deletesPersonalDataOfOldArchivedEvents() {
        HelperEvent old = eventRepository.save(HelperEvent.builder().name("Alt")
                .firstDay(LocalDate.of(2026, 7, 1)).lastDay(LocalDate.of(2026, 7, 2))
                .status(HelperEventStatus.ARCHIVED).build());
        HelperEvent current = eventRepository.save(HelperEvent.builder().name("Neu")
                .firstDay(LocalDate.of(2027, 7, 1)).lastDay(LocalDate.of(2027, 7, 2))
                .status(HelperEventStatus.OPEN).build());
        helperAt(old, "Dora", null, LocalDate.of(2026, 7, 1));
        helperAt(old, "Emil", null, LocalDate.of(2026, 7, 1));
        Helper emil = helperRepository.findByEmail("emil@example.org").orElseThrow();
        emil.getAvailabilities().add(HelperAvailability.builder().helper(emil).event(current)
                .day(LocalDate.of(2027, 7, 1)).build());
        helperRepository.saveAndFlush(emil);

        retentionScheduler.setClock(Clock.fixed(LocalDate.of(2027, 3, 1).atStartOfDay(UTC).toInstant(), UTC));
        retentionScheduler.deleteExpiredPersonalData();

        assertThat(helperRepository.findByEmail("dora@example.org")).isEmpty();
        assertThat(helperRepository.findByEmail("emil@example.org")).isPresent();
        assertThat(availabilityRepository.findByEventOrderByDayAsc(old)).isEmpty();
        assertThat(eventRepository.findById(old.getId())).isPresent();
    }
}
