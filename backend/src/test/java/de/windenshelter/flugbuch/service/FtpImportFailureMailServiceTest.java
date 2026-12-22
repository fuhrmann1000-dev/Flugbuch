package de.windenshelter.flugbuch.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import de.windenshelter.flugbuch.configuration.ftp.FtpProperties;
import de.windenshelter.flugbuch.configuration.ftp.FtpSettingsProvider;

class FtpImportFailureMailServiceTest {

    private final JavaMailSender mailSender = mock(JavaMailSender.class);
    private final FtpProperties properties = new FtpProperties();
    private final FtpSettingsProvider provider = mock(FtpSettingsProvider.class);
    private final FtpImportFailureMailService service = new FtpImportFailureMailService(mailSender, provider);

    {
        when(provider.current()).thenReturn(properties);
    }

    @Test
    void sendsMailWithDetails() {
        properties.setFailureMailTo("admin@example.org");
        properties.setMailFrom("flugbuch@example.org");

        service.sendFailure("Login abgelehnt");

        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());
        SimpleMailMessage mail = captor.getValue();
        assertThat(mail.getTo()).containsExactly("admin@example.org");
        assertThat(mail.getFrom()).isEqualTo("flugbuch@example.org");
        assertThat(mail.getText()).contains("Login abgelehnt");
    }

    @Test
    void withoutRecipient_sendsNothing() {
        properties.setFailureMailTo("");

        service.sendFailure("egal");

        verifyNoInteractions(mailSender);
    }

    @Test
    void mailError_isSwallowed() {
        properties.setFailureMailTo("admin@example.org");
        doThrow(new MailSendException("SMTP down")).when(mailSender).send(any(SimpleMailMessage.class));

        service.sendFailure("egal");

        verify(mailSender).send(any(SimpleMailMessage.class));
    }
}
