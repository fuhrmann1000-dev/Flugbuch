package de.windenshelter.flugbuch.service;

import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import de.windenshelter.flugbuch.configuration.ftp.FtpProperties;
import de.windenshelter.flugbuch.configuration.ftp.FtpSettingsProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** Tells the admin that the nightly Schleppkladde import failed after all retries (ticket #69). */
@Slf4j
@Service
@RequiredArgsConstructor
public class FtpImportFailureMailService {

    private final JavaMailSender mailSender;
    private final FtpSettingsProvider settingsProvider;

    public void sendFailure(String details) {
        FtpProperties ftpProperties = settingsProvider.current();
        String recipient = ftpProperties.getFailureMailTo();
        if (recipient == null || recipient.isBlank()) {
            log.warn("FTP import failed and FTP_FAILURE_MAIL_TO is not set, no mail sent");
            return;
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(ftpProperties.getMailFrom());
        message.setTo(recipient);
        message.setSubject("Flugbuch: Import der Schleppkladde fehlgeschlagen");
        message.setText("""
                Der nächtliche Abruf der Schleppkladde vom FTP-Server ist auch nach \
                den Wiederholungen fehlgeschlagen.

                %s

                Der Abruf kann in der Datenverwaltung von Hand erneut gestartet \
                werden (POST /api/v1/imports/ftp).
                """.formatted(details));
        try {
            mailSender.send(message);
        } catch (MailException e) {
            log.error("Could not send FTP import failure mail to {}: {}", recipient, e.getMessage(), e);
        }
    }
}
