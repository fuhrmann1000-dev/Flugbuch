package de.windenshelter.flugbuch.service;

import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.core.io.FileSystemResource;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import de.windenshelter.flugbuch.model.PrintJob;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** Mails unprinted daily printouts to the admin, PDFs attached (ticket #68). */
@Slf4j
@Service
@RequiredArgsConstructor
public class PrintFailureMailService {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

    private final JavaMailSender mailSender;
    private final PrintJobService printJobService;

    /** @return true if the mail went out */
    public boolean send(String to, String from, List<PrintJob> jobs) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setTo(to);
            if (from != null && !from.isBlank()) {
                helper.setFrom(from);
            }
            helper.setSubject("Flugbuch: Tagesausdruck wurde nicht gedruckt");
            StringBuilder text = new StringBuilder("""
                    Der Druckrechner im Flugvorbereitungsraum hat diese Ausdrucke bis heute \
                    früh nicht abgeholt. Ist der Rechner aus oder ohne Internet?

                    """);
            for (PrintJob job : jobs) {
                text.append("- ").append(job.getFlightDate().format(DATE)).append(", ")
                        .append(job.getCategory().title()).append(", ")
                        .append(job.getFlightCount()).append(" Einträge\n");
                helper.addAttachment(job.getFileName(), new FileSystemResource(printJobService.file(job)));
            }
            text.append("\nDie PDFs hängen an. Sobald der Rechner wieder läuft, druckt er sie nach.\n");
            helper.setText(text.toString());
            mailSender.send(message);
            return true;
        } catch (MessagingException | MailException e) {
            log.error("Could not send print failure mail to {}: {}", to, e.getMessage(), e);
            return false;
        }
    }
}
