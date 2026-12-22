package de.windenshelter.flugbuch.service.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import de.windenshelter.flugbuch.dto.HelperAdminDto;
import de.windenshelter.flugbuch.dto.HelperEventDaysDto;
import de.windenshelter.flugbuch.dto.HelperPublicDto;
import de.windenshelter.flugbuch.dto.HelperRegistrationRequest;
import de.windenshelter.flugbuch.model.Helper;
import de.windenshelter.flugbuch.model.HelperConfirmationToken;
import de.windenshelter.flugbuch.model.HelperEvent;
import de.windenshelter.flugbuch.model.HelperEventStatus;
import de.windenshelter.flugbuch.repository.HelperConfirmationTokenRepository;
import de.windenshelter.flugbuch.repository.HelperEventRepository;
import de.windenshelter.flugbuch.repository.HelperRepository;
import de.windenshelter.flugbuch.service.HelperEventService;
import de.windenshelter.flugbuch.service.HelperService;

/**
 * {@link HelperService} against a real (H2) database (tickets #54, #66):
 * nothing is stored before confirming, one row per email, several events
 * with different days, date checks, deadline, withdrawal, public view.
 */
@SpringBootTest
@Transactional
class HelperServiceIntegrationTest {

    private static final LocalDate TODAY = LocalDate.of(2027, 5, 1);

    @Autowired
    private HelperService helperService;
    @Autowired
    private HelperEventService helperEventService;
    @Autowired
    private HelperRepository helperRepository;
    @Autowired
    private HelperEventRepository eventRepository;
    @Autowired
    private HelperConfirmationTokenRepository tokenRepository;
    @MockitoBean
    private JavaMailSender mailSender;

    private HelperEvent hg;
    private HelperEvent pg;

    @BeforeEach
    void setUp() {
        helperEventService.setClock(Clock.fixed(TODAY.atStartOfDay(ZoneId.of("UTC")).toInstant(), ZoneId.of("UTC")));
        hg = eventRepository.save(event("Test HG", LocalDate.of(2027, 7, 26), LocalDate.of(2027, 7, 30), HelperEventStatus.OPEN));
        pg = eventRepository.save(event("Test PG", LocalDate.of(2027, 8, 2), LocalDate.of(2027, 8, 6), HelperEventStatus.OPEN));
    }

    @AfterEach
    void resetClock() {
        helperEventService.setClock(Clock.systemDefaultZone());
    }

    private static HelperEvent event(String name, LocalDate first, LocalDate last, HelperEventStatus status) {
        return HelperEvent.builder().name(name).firstDay(first).lastDay(last).status(status).build();
    }

    private static HelperEventDaysDto days(HelperEvent event, LocalDate... dates) {
        return HelperEventDaysDto.builder().eventId(event.getId()).dates(List.of(dates)).build();
    }

    private HelperRegistrationRequest request(HelperEventDaysDto... events) {
        HelperRegistrationRequest request = new HelperRegistrationRequest();
        request.setFirstName("Erika");
        request.setLastName("Musterfrau");
        request.setPhone("0123456789");
        request.setEmail("erika.musterfrau@edpu.de");
        request.setSkills("radio, retrieval");
        request.setEvents(List.of(events));
        return request;
    }

    private void submitAndConfirm(HelperRegistrationRequest request) {
        helperService.submitRegistration(request);
        HelperConfirmationToken token = tokenRepository.findAll().stream()
                .filter(t -> !t.isUsed()).findFirst().orElseThrow();
        helperService.confirm(token.getToken());
    }

    private Helper onlyHelper() {
        List<Helper> helpers = helperRepository.findAll();
        assertThat(helpers).hasSize(1);
        return helpers.getFirst();
    }

    @Test
    void submitWithoutConfirming_createsNoHelper() {
        helperService.submitRegistration(request(days(hg, LocalDate.of(2027, 7, 27))));

        assertThat(helperRepository.findAll()).isEmpty();
    }

    @Test
    void oneEmail_twoEvents_differentDays() {
        submitAndConfirm(request(
                days(hg, LocalDate.of(2027, 7, 26), LocalDate.of(2027, 7, 27)),
                days(pg, LocalDate.of(2027, 8, 6))));

        assertThat(onlyHelper().getAvailabilities()).hasSize(3);
        List<HelperAdminDto> forPg = helperService.getAdminList(pg.getId());
        assertThat(forPg).hasSize(1);
        assertThat(forPg.getFirst().getEvents()).singleElement()
                .satisfies(e -> assertThat(e.getDates()).containsExactly(LocalDate.of(2027, 8, 6)));
    }

    @Test
    void laterSubmission_changesOnlyListedEvents_andKeepsOneRow() {
        submitAndConfirm(request(days(hg, LocalDate.of(2027, 7, 26))));
        submitAndConfirm(request(days(pg, LocalDate.of(2027, 8, 3))));
        submitAndConfirm(request(days(hg, LocalDate.of(2027, 7, 26), LocalDate.of(2027, 7, 28))));

        Helper helper = onlyHelper();
        assertThat(helper.getAvailabilities()).extracting(a -> a.getDay())
                .containsExactlyInAnyOrder(LocalDate.of(2027, 7, 26), LocalDate.of(2027, 7, 28), LocalDate.of(2027, 8, 3));
    }

    @Test
    void emptyDays_withdrawsFromThatEvent() {
        submitAndConfirm(request(days(hg, LocalDate.of(2027, 7, 26)), days(pg, LocalDate.of(2027, 8, 2))));
        submitAndConfirm(request(days(hg)));

        assertThat(onlyHelper().getAvailabilities()).extracting(a -> a.getEvent().getId()).containsExactly(pg.getId());
    }

    @Test
    void newHelperWithoutDays_isRejected() {
        assertThatThrownBy(() -> helperService.submitRegistration(request(days(hg))))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("at least one day");
    }

    @Test
    void dayOutsideEvent_isRejected() {
        assertThatThrownBy(() -> helperService.submitRegistration(request(days(hg, LocalDate.of(2027, 8, 2)))))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("is not a day of");
    }

    @Test
    void sameEventTwice_isRejected() {
        assertThatThrownBy(() -> helperService.submitRegistration(request(
                days(hg, LocalDate.of(2027, 7, 26)), days(hg, LocalDate.of(2027, 7, 27)))))
                .hasMessageContaining("listed twice");
    }

    @Test
    void unknownEvent_isRejected() {
        HelperEventDaysDto unknown = HelperEventDaysDto.builder().eventId(999_999L).dates(List.of()).build();
        assertThatThrownBy(() -> helperService.submitRegistration(request(unknown)))
                .hasMessageContaining("Unknown event");
    }

    @Test
    void afterDeadline_orNotOpen_isRejected() {
        hg.setRegistrationDeadline(TODAY.minusDays(1));
        pg.setStatus(HelperEventStatus.DRAFT);

        assertThatThrownBy(() -> helperService.submitRegistration(request(days(hg, LocalDate.of(2027, 7, 26)))))
                .hasMessageContaining("closed");
        assertThatThrownBy(() -> helperService.submitRegistration(request(days(pg, LocalDate.of(2027, 8, 2)))))
                .hasMessageContaining("closed");
    }

    @Test
    void confirm_sameTokenTwice_secondAttemptFails() {
        helperService.submitRegistration(request(days(hg, LocalDate.of(2027, 7, 26))));
        String token = tokenRepository.findAll().getFirst().getToken();
        helperService.confirm(token);

        assertThatThrownBy(() -> helperService.confirm(token)).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void publicList_hidesContactDetails_andArchivedEvents() {
        submitAndConfirm(request(days(hg, LocalDate.of(2027, 7, 26)), days(pg, LocalDate.of(2027, 8, 2))));
        pg.setStatus(HelperEventStatus.ARCHIVED);
        eventRepository.saveAndFlush(pg);

        List<HelperPublicDto> list = helperService.getPublicList();

        assertThat(list).singleElement().satisfies(dto -> {
            assertThat(dto.getFirstName()).isEqualTo("Erika");
            assertThat(dto.getEvents()).extracting(HelperEventDaysDto::getEventName).containsExactly("Test HG");
        });
    }

    @Test
    void delete_removesHelperWithDays() {
        submitAndConfirm(request(days(hg, LocalDate.of(2027, 7, 26))));

        helperService.delete(onlyHelper().getId());

        assertThat(helperRepository.findAll()).isEmpty();
        assertThatThrownBy(() -> helperService.delete(123_456L)).hasMessageContaining("not found");
    }

    @Test
    void expiredToken_isRejected() {
        helperService.submitRegistration(request(days(hg, LocalDate.of(2027, 7, 26))));
        HelperConfirmationToken token = tokenRepository.findAll().getFirst();
        token.setExpiresAt(Instant.now().minusSeconds(1));

        assertThatThrownBy(() -> helperService.confirm(token.getToken())).isInstanceOf(ResponseStatusException.class);
    }
}
