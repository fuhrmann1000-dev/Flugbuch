package de.windenshelter.flugbuch.configuration.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;

import jakarta.mail.internet.MimeMessage;

class DynamicMailSenderTest {

    private final MailSettingsProvider provider = mock(MailSettingsProvider.class);
    private final DynamicMailSender sender = new DynamicMailSender(provider);

    @Test
    void takesOverCurrentSettings_andReappliesOnChange() {
        when(provider.current()).thenReturn(
                new EffectiveMailSettings("smtp.example.org", 465, "user", "pw", true, false, true, null));

        MimeMessage message = sender.createMimeMessage();

        assertThat(message).isNotNull();
        assertThat(sender.getHost()).isEqualTo("smtp.example.org");
        assertThat(sender.getPort()).isEqualTo(465);
        assertThat(sender.getUsername()).isEqualTo("user");
        assertThat(sender.getJavaMailProperties().getProperty("mail.smtp.ssl.enable")).isEqualTo("true");

        when(provider.current()).thenReturn(
                new EffectiveMailSettings("mail.other.org", 587, "", "", false, true, false, "a@b.de"));
        sender.applyCurrentSettings();

        assertThat(sender.getHost()).isEqualTo("mail.other.org");
        assertThat(sender.getUsername()).isNull();
        assertThat(sender.getJavaMailProperties().getProperty("mail.smtp.starttls.enable")).isEqualTo("true");
    }
}
