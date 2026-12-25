package de.windenshelter.flugbuch.service.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import de.windenshelter.flugbuch.configuration.print.PrintProperties;
import de.windenshelter.flugbuch.model.PrintCategory;
import de.windenshelter.flugbuch.model.PrintJob;
import de.windenshelter.flugbuch.service.DailyFlightLogPrintService;
import de.windenshelter.flugbuch.service.PrintClientSettingsService;
import de.windenshelter.flugbuch.service.PrintFailureMailService;
import de.windenshelter.flugbuch.service.PrintJobService;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.Session;

/** Print jobs, token and failure mail against H2 (ticket #68). */
@SpringBootTest(properties = "print.output-directory=${java.io.tmpdir}/flugbuch-print-test")
@Transactional
class PrintJobServiceIntegrationTest {

    @Autowired
    private PrintJobService printJobService;
    @Autowired
    private PrintClientSettingsService settingsService;
    @Autowired
    private PrintFailureMailService mailService;
    @Autowired
    private PrintProperties printProperties;
    @MockitoBean
    private DailyFlightLogPrintService printService;
    @MockitoBean
    private JavaMailSender mailSender;

    private Path pdf;

    @BeforeEach
    void setUp() throws Exception {
        Path dir = Path.of(printProperties.getOutputDirectory());
        Files.createDirectories(dir);
        pdf = dir.resolve("flugbuch-2027-07-26-ul.pdf");
        Files.writeString(pdf, "%PDF-test");
    }

    private void generates(PrintCategory... categories) throws Exception {
        given(printService.generateDailyPrints(LocalDate.of(2027, 7, 26))).willReturn(
                java.util.Arrays.stream(categories).map(c -> new DailyFlightLogPrintService.GeneratedPrint(c, pdf, 4)).toList());
    }

    @Test
    void jobs_createdPendingPrinted_andRecreatedWithoutDuplicates() throws Exception {
        generates(PrintCategory.UL, PrintCategory.HG_GS);

        List<PrintJob> first = printJobService.createJobs(LocalDate.of(2027, 7, 26));
        printJobService.createJobs(LocalDate.of(2027, 7, 26));

        assertThat(first).hasSize(2);
        assertThat(printJobService.pending()).hasSize(2);
        PrintJob ul = printJobService.pending().stream().filter(j -> j.getCategory() == PrintCategory.UL).findFirst().orElseThrow();
        assertThat(new String(printJobService.pdf(ul.getId()))).isEqualTo("%PDF-test");

        printJobService.markPrinted(ul.getId());
        printJobService.markPrinted(ul.getId());

        assertThat(printJobService.pending()).hasSize(1);
        assertThat(printJobService.recent()).hasSizeGreaterThanOrEqualTo(2);
        assertThatThrownBy(() -> printJobService.markPrinted(999_999L)).hasMessageContaining("not found");
    }

    @Test
    void noFlights_noJobs() throws Exception {
        generates();

        assertThat(printJobService.createJobs(LocalDate.of(2027, 7, 26))).isEmpty();
    }

    @Test
    void overdue_andFailureMailWithAttachment() throws Exception {
        generates(PrintCategory.UL);
        List<PrintJob> jobs = printJobService.createJobs(LocalDate.of(2027, 7, 26));
        given(mailSender.createMimeMessage()).willReturn(new MimeMessage((Session) null));

        List<PrintJob> overdue = printJobService.overdue(Instant.now().plusSeconds(60));
        assertThat(overdue).extracting(PrintJob::getId).containsExactly(jobs.getFirst().getId());

        assertThat(mailService.send("admin@x.de", "flugbuch@x.de", overdue)).isTrue();
        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        org.mockito.Mockito.verify(mailSender).send(captor.capture());
        MimeMultipart multipart = (MimeMultipart) captor.getValue().getContent();
        assertThat(multipart.getCount()).isGreaterThanOrEqualTo(2);

        printJobService.markFailureMailed(overdue);
        assertThat(printJobService.overdue(Instant.now().plusSeconds(60))).isEmpty();
    }

    @Test
    void failureMail_errorIsReported() {
        given(mailSender.createMimeMessage()).willReturn(new MimeMessage((Session) null));
        org.mockito.Mockito.doThrow(new org.springframework.mail.MailSendException("down"))
                .when(mailSender).send(any(MimeMessage.class));

        assertThat(mailService.send("admin@x.de", null, List.of())).isFalse();
    }

    @Test
    void token_shownOnce_storedHashed_verified() {
        assertThat(settingsService.verifyAndTouch("x")).isFalse();

        String token = settingsService.newToken("admin@x.de");

        assertThat(token).hasSizeGreaterThan(30);
        assertThat(settingsService.get().getTokenHash()).isNotEqualTo(token).hasSize(64);
        assertThat(settingsService.verifyAndTouch(token)).isTrue();
        assertThat(settingsService.get().getLastSeenAt()).isNotNull();
        assertThat(settingsService.verifyAndTouch("wrong")).isFalse();
        assertThat(settingsService.verifyAndTouch(" ")).isFalse();

        assertThat(settingsService.save(true, " admin@x.de ", "admin").getFailureMailTo()).isEqualTo("admin@x.de");
        assertThat(settingsService.get().isEnabled()).isTrue();
    }
}
