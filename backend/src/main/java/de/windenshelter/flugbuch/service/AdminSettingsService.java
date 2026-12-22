package de.windenshelter.flugbuch.service;

import java.time.Instant;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import de.windenshelter.flugbuch.configuration.ftp.FtpFileFetcher;
import de.windenshelter.flugbuch.configuration.ftp.FtpProperties;
import de.windenshelter.flugbuch.configuration.ftp.FtpSettingsProvider;
import de.windenshelter.flugbuch.configuration.mail.EffectiveMailSettings;
import de.windenshelter.flugbuch.configuration.mail.MailSettingsProvider;
import de.windenshelter.flugbuch.configuration.settings.SecretCipher;
import de.windenshelter.flugbuch.dto.ConnectionTestResultDto;
import de.windenshelter.flugbuch.dto.FtpSettingsDto;
import de.windenshelter.flugbuch.dto.FtpSettingsRequest;
import de.windenshelter.flugbuch.dto.MailSettingsDto;
import de.windenshelter.flugbuch.dto.MailSettingsRequest;
import de.windenshelter.flugbuch.model.FtpSettings;
import de.windenshelter.flugbuch.model.MailSettings;
import de.windenshelter.flugbuch.repository.FtpSettingsRepository;
import de.windenshelter.flugbuch.repository.MailSettingsRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Admin-only connection settings (ticket #74): FTP access for the
 * Schleppkladde import and the SMTP server. Values saved here override the
 * environment; passwords are stored encrypted and never returned.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminSettingsService {

    static final String DATABASE = "DATABASE";
    static final String ENVIRONMENT = "ENVIRONMENT";

    private final FtpSettingsRepository ftpRepository;
    private final MailSettingsRepository mailRepository;
    private final FtpSettingsProvider ftpSettingsProvider;
    private final MailSettingsProvider mailSettingsProvider;
    private final SecretCipher cipher;
    private final FtpFileFetcher ftpFileFetcher;
    private final JavaMailSender mailSender;

    // ---- FTP -------------------------------------------------------------

    @Transactional(readOnly = true)
    public FtpSettingsDto getFtp() {
        FtpProperties p = ftpSettingsProvider.current();
        FtpSettingsDto.FtpSettingsDtoBuilder dto = FtpSettingsDto.builder()
                .source(ftpSettingsProvider.isFromDatabase() ? DATABASE : ENVIRONMENT)
                .enabled(p.isEnabled())
                .host(p.getHost())
                .port(p.getPort())
                .username(p.getUsername())
                .passwordSet(p.getPassword() != null && !p.getPassword().isBlank())
                .secure(p.isSecure())
                .remoteDirectory(p.getRemoteDirectory())
                .filePattern(p.getFilePattern())
                .failureMailTo(p.getFailureMailTo())
                .encryptionAvailable(cipher.isAvailable());
        ftpRepository.findById(FtpSettings.SINGLETON_ID)
                .ifPresent(s -> dto.updatedAt(s.getUpdatedAt()).updatedBy(s.getUpdatedBy()));
        return dto.build();
    }

    @Transactional
    public FtpSettingsDto saveFtp(FtpSettingsRequest request, String user) {
        if (request.isEnabled() && isBlank(request.getHost())) {
            throw badRequest("A host is required when the import is enabled");
        }
        try {
            Pattern.compile(request.getFilePattern());
        } catch (PatternSyntaxException e) {
            throw badRequest("The file pattern is not a valid regular expression: " + e.getDescription());
        }
        FtpSettings settings = ftpRepository.findById(FtpSettings.SINGLETON_ID).orElse(null);
        String passwordEncrypted = newSecret(request.getPassword(),
                settings != null ? settings.getPasswordEncrypted() : null,
                settings == null ? ftpSettingsProvider.current().getPassword() : null);
        if (settings == null) {
            settings = FtpSettings.builder().id(FtpSettings.SINGLETON_ID).build();
        }
        settings.setEnabled(request.isEnabled());
        settings.setHost(trim(request.getHost()));
        settings.setPort(request.getPort());
        settings.setUsername(trim(request.getUsername()));
        settings.setPasswordEncrypted(passwordEncrypted);
        settings.setSecure(request.isSecure());
        settings.setRemoteDirectory(request.getRemoteDirectory().trim());
        settings.setFilePattern(request.getFilePattern().trim());
        settings.setFailureMailTo(trim(request.getFailureMailTo()));
        settings.setUpdatedAt(Instant.now());
        settings.setUpdatedBy(user);
        ftpRepository.save(settings);
        log.info("FTP settings changed by {} (host {}, enabled {})", user, settings.getHost(), settings.isEnabled());
        return getFtp();
    }

    @Transactional
    public FtpSettingsDto resetFtp(String user) {
        ftpRepository.deleteById(FtpSettings.SINGLETON_ID);
        log.info("FTP settings reset to environment by {}", user);
        return getFtp();
    }

    public ConnectionTestResultDto testFtp() {
        try {
            int files = ftpFileFetcher.testConnection();
            return new ConnectionTestResultDto(true, "Login OK, " + files + " matching file(s) in the directory");
        } catch (FtpDownloadException e) {
            log.warn("FTP connection test failed: {}", e.getMessage());
            return new ConnectionTestResultDto(false, rootMessage(e));
        }
    }

    // ---- Mail ------------------------------------------------------------

    @Transactional(readOnly = true)
    public MailSettingsDto getMail() {
        EffectiveMailSettings m = mailSettingsProvider.current();
        MailSettingsDto.MailSettingsDtoBuilder dto = MailSettingsDto.builder()
                .source(mailSettingsProvider.isFromDatabase() ? DATABASE : ENVIRONMENT)
                .host(m.host())
                .port(m.port())
                .username(m.username())
                .passwordSet(m.password() != null && !m.password().isBlank())
                .auth(m.auth())
                .starttls(m.starttls())
                .ssl(m.ssl())
                .fromAddress(m.fromAddress())
                .encryptionAvailable(cipher.isAvailable());
        mailRepository.findById(MailSettings.SINGLETON_ID)
                .ifPresent(s -> dto.updatedAt(s.getUpdatedAt()).updatedBy(s.getUpdatedBy()));
        return dto.build();
    }

    @Transactional
    public MailSettingsDto saveMail(MailSettingsRequest request, String user) {
        if (request.isSsl() && request.isStarttls()) {
            throw badRequest("Choose either SSL/TLS (port 465) or STARTTLS (port 587), not both");
        }
        MailSettings settings = mailRepository.findById(MailSettings.SINGLETON_ID).orElse(null);
        String passwordEncrypted = newSecret(request.getPassword(),
                settings != null ? settings.getPasswordEncrypted() : null,
                settings == null ? mailSettingsProvider.defaults().password() : null);
        if (settings == null) {
            settings = MailSettings.builder().id(MailSettings.SINGLETON_ID).build();
        }
        settings.setHost(request.getHost().trim());
        settings.setPort(request.getPort());
        settings.setUsername(trim(request.getUsername()));
        settings.setPasswordEncrypted(passwordEncrypted);
        settings.setAuth(request.isAuth());
        settings.setStarttls(request.isStarttls());
        settings.setSsl(request.isSsl());
        settings.setFromAddress(trim(request.getFromAddress()));
        settings.setUpdatedAt(Instant.now());
        settings.setUpdatedBy(user);
        mailRepository.save(settings);
        log.info("Mail settings changed by {} (host {}:{})", user, settings.getHost(), settings.getPort());
        return getMail();
    }

    @Transactional
    public MailSettingsDto resetMail(String user) {
        mailRepository.deleteById(MailSettings.SINGLETON_ID);
        log.info("Mail settings reset to environment by {}", user);
        return getMail();
    }

    public ConnectionTestResultDto testMail(String to) {
        if (isBlank(to) || !to.contains("@")) {
            throw badRequest("Please enter a recipient address");
        }
        SimpleMailMessage message = new SimpleMailMessage();
        EffectiveMailSettings m = mailSettingsProvider.current();
        message.setFrom(isBlank(m.fromAddress()) ? (isBlank(m.username()) ? "flugbuch@localhost" : m.username())
                : m.fromAddress());
        message.setTo(to.trim());
        message.setSubject("Flugbuch: Testmail");
        message.setText("Diese Testmail wurde aus den Einstellungen des Flugbuchs verschickt. "
                + "Der Mailversand funktioniert.");
        try {
            mailSender.send(message);
            return new ConnectionTestResultDto(true, "Test mail sent to " + to.trim());
        } catch (MailException e) {
            log.warn("Mail connection test failed: {}", e.getMessage());
            return new ConnectionTestResultDto(false, rootMessage(e));
        }
    }

    // ---- helpers ---------------------------------------------------------

    /**
     * New value typed in: encrypt it. Nothing typed: keep the stored one, or on
     * the first save take over the password from the environment.
     */
    private String newSecret(String typed, String stored, String fromEnvironment) {
        String plain = !isBlank(typed) ? typed : (stored == null && !isBlank(fromEnvironment) ? fromEnvironment : null);
        if (plain == null) {
            return stored;
        }
        if (!cipher.isAvailable()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Passwords cannot be stored: SETTINGS_ENCRYPTION_KEY is not set on the server");
        }
        return cipher.encrypt(plain);
    }

    private static String rootMessage(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        String root = t.getMessage();
        return root == null || root.equals(e.getMessage()) ? e.getMessage() : e.getMessage() + " (" + root + ")";
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String trim(String value) {
        return isBlank(value) ? null : value.trim();
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
