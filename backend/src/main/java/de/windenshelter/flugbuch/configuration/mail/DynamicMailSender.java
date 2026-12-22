package de.windenshelter.flugbuch.configuration.mail;

import java.util.Objects;
import java.util.Properties;

import org.springframework.mail.MailException;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;

/**
 * The application's only {@code JavaMailSender} (ticket #74). Before each
 * mail it takes over the SMTP settings currently in effect - from the
 * database if the admin saved some, otherwise from the environment - so a
 * change in the app applies to the next mail without a restart. Its presence
 * makes Spring Boot's own mail auto-configuration step aside.
 */
@Component
public class DynamicMailSender extends JavaMailSenderImpl {

    private static final String TIMEOUT_MS = "10000";

    private final MailSettingsProvider settingsProvider;
    private EffectiveMailSettings applied;

    public DynamicMailSender(MailSettingsProvider settingsProvider) {
        this.settingsProvider = settingsProvider;
        setDefaultEncoding("UTF-8");
    }

    @Override
    public MimeMessage createMimeMessage() {
        applyCurrentSettings();
        return super.createMimeMessage();
    }

    @Override
    protected void doSend(MimeMessage[] mimeMessages, Object[] originalMessages) throws MailException {
        EffectiveMailSettings settings = applyCurrentSettings();
        if (settings.fromAddress() != null && !settings.fromAddress().isBlank()) {
            for (MimeMessage message : mimeMessages) {
                try {
                    message.setFrom(new InternetAddress(settings.fromAddress()));
                } catch (MessagingException e) {
                    throw new MailPreparationException("Invalid sender address " + settings.fromAddress(), e);
                }
            }
        }
        super.doSend(mimeMessages, originalMessages);
    }

    synchronized EffectiveMailSettings applyCurrentSettings() {
        EffectiveMailSettings current = settingsProvider.current();
        if (Objects.equals(current, applied)) {
            return current;
        }
        setHost(current.host());
        setPort(current.port());
        setUsername(blankToNull(current.username()));
        setPassword(blankToNull(current.password()));
        Properties props = new Properties();
        props.setProperty("mail.smtp.auth", String.valueOf(current.auth()));
        props.setProperty("mail.smtp.starttls.enable", String.valueOf(current.starttls()));
        props.setProperty("mail.smtp.ssl.enable", String.valueOf(current.ssl()));
        props.setProperty("mail.smtp.connectiontimeout", TIMEOUT_MS);
        props.setProperty("mail.smtp.timeout", TIMEOUT_MS);
        props.setProperty("mail.smtp.writetimeout", TIMEOUT_MS);
        setJavaMailProperties(props);
        applied = current;
        return current;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
