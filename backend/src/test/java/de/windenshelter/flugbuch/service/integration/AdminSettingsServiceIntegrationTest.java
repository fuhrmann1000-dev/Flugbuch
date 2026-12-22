package de.windenshelter.flugbuch.service.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import de.windenshelter.flugbuch.configuration.ftp.FtpFileFetcher;
import de.windenshelter.flugbuch.configuration.ftp.FtpSettingsProvider;
import de.windenshelter.flugbuch.configuration.mail.MailSettingsProvider;
import de.windenshelter.flugbuch.dto.FtpSettingsDto;
import de.windenshelter.flugbuch.dto.FtpSettingsRequest;
import de.windenshelter.flugbuch.dto.MailSettingsDto;
import de.windenshelter.flugbuch.dto.MailSettingsRequest;
import de.windenshelter.flugbuch.model.FtpSettings;
import de.windenshelter.flugbuch.repository.FtpSettingsRepository;
import de.windenshelter.flugbuch.service.AdminSettingsService;
import de.windenshelter.flugbuch.service.FtpDownloadException;

/** Connection settings against H2 (ticket #74): stored encrypted, never returned, effective at once. */
@SpringBootTest
@Transactional
class AdminSettingsServiceIntegrationTest {

    @Autowired
    private AdminSettingsService service;
    @Autowired
    private FtpSettingsProvider ftpSettingsProvider;
    @Autowired
    private MailSettingsProvider mailSettingsProvider;
    @Autowired
    private FtpSettingsRepository ftpRepository;
    @MockitoBean
    private FtpFileFetcher ftpFileFetcher;
    @MockitoBean
    private JavaMailSender mailSender;

    private static FtpSettingsRequest ftpRequest(String password) {
        FtpSettingsRequest r = new FtpSettingsRequest();
        r.setEnabled(true);
        r.setHost(" dd48034.kasserver.com ");
        r.setPort(21);
        r.setUsername("f0");
        r.setPassword(password);
        r.setFailureMailTo("admin@example.org");
        return r;
    }

    @Test
    void ftp_withoutDatabaseValues_comesFromEnvironment() {
        FtpSettingsDto dto = service.getFtp();

        assertThat(dto.getSource()).isEqualTo("ENVIRONMENT");
        assertThat(dto.isEncryptionAvailable()).isTrue();
    }

    @Test
    void ftp_savedEncrypted_neverReturned_effectiveAtOnce_andResettable() {
        FtpSettingsDto saved = service.saveFtp(ftpRequest("geheim"), "admin@x.de");

        assertThat(saved.getSource()).isEqualTo("DATABASE");
        assertThat(saved.isPasswordSet()).isTrue();
        assertThat(saved.getHost()).isEqualTo("dd48034.kasserver.com");
        assertThat(saved.getUpdatedBy()).isEqualTo("admin@x.de");
        FtpSettings row = ftpRepository.findById(FtpSettings.SINGLETON_ID).orElseThrow();
        assertThat(row.getPasswordEncrypted()).startsWith("v1:").doesNotContain("geheim");
        assertThat(ftpSettingsProvider.current().getPassword()).isEqualTo("geheim");
        assertThat(ftpSettingsProvider.current().getLocalDirectory()).isNotBlank();

        // Empty password keeps the stored one.
        service.saveFtp(ftpRequest(""), "admin@x.de");
        assertThat(ftpSettingsProvider.current().getPassword()).isEqualTo("geheim");

        assertThat(service.resetFtp("admin@x.de").getSource()).isEqualTo("ENVIRONMENT");
    }

    @Test
    void ftp_validation() {
        FtpSettingsRequest noHost = ftpRequest(null);
        noHost.setHost(" ");
        assertThatThrownBy(() -> service.saveFtp(noHost, "a")).hasMessageContaining("host is required");

        FtpSettingsRequest badPattern = ftpRequest(null);
        badPattern.setFilePattern("([");
        assertThatThrownBy(() -> service.saveFtp(badPattern, "a")).hasMessageContaining("regular expression");
    }

    @Test
    void ftp_test_reportsSuccessAndFailure() {
        given(ftpFileFetcher.testConnection()).willReturn(3);
        assertThat(service.testFtp().ok()).isTrue();
        assertThat(service.testFtp().message()).contains("3");

        given(ftpFileFetcher.testConnection())
                .willThrow(new FtpDownloadException("login failed", new RuntimeException("530 Login incorrect")));
        assertThat(service.testFtp().ok()).isFalse();
        assertThat(service.testFtp().message()).contains("login failed").contains("530");
    }

    @Test
    void mail_saved_effective_andTestMailSent() {
        MailSettingsRequest r = new MailSettingsRequest();
        r.setHost("smtp.ionos.de");
        r.setPort(587);
        r.setUsername("flugbuch@windenshelter.de");
        r.setPassword("pw");
        r.setFromAddress("flugbuch@windenshelter.de");

        MailSettingsDto dto = service.saveMail(r, "admin@x.de");

        assertThat(dto.getSource()).isEqualTo("DATABASE");
        assertThat(dto.isPasswordSet()).isTrue();
        assertThat(mailSettingsProvider.current().password()).isEqualTo("pw");

        assertThat(service.testMail("ziel@example.org").ok()).isTrue();
        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());
        assertThat(captor.getValue().getTo()).containsExactly("ziel@example.org");
        assertThat(captor.getValue().getFrom()).isEqualTo("flugbuch@windenshelter.de");

        doThrow(new MailSendException("Authentication failed")).when(mailSender).send(any(SimpleMailMessage.class));
        assertThat(service.testMail("ziel@example.org").ok()).isFalse();
        assertThatThrownBy(() -> service.testMail(" ")).hasMessageContaining("recipient");

        assertThat(service.resetMail("admin@x.de").getSource()).isEqualTo("ENVIRONMENT");
    }

    @Test
    void mail_sslAndStarttlsTogether_isRejected() {
        MailSettingsRequest r = new MailSettingsRequest();
        r.setHost("smtp.ionos.de");
        r.setSsl(true);
        r.setStarttls(true);

        assertThatThrownBy(() -> service.saveMail(r, "a")).hasMessageContaining("either");
        assertThat(service.getMail().getSource()).isEqualTo("ENVIRONMENT");
    }
}
