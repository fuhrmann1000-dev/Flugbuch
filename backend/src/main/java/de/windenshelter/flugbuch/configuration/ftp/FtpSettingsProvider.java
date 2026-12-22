package de.windenshelter.flugbuch.configuration.ftp;

import org.springframework.stereotype.Component;

import de.windenshelter.flugbuch.configuration.settings.SecretCipher;
import de.windenshelter.flugbuch.model.FtpSettings;
import de.windenshelter.flugbuch.repository.FtpSettingsRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Effective FTP settings (ticket #74): the admin's values from the database
 * if there are any, otherwise the {@code FTP_*} values from the environment.
 * Read anew on every run, so a change in the app applies without a restart.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FtpSettingsProvider {

    private final FtpProperties defaults;
    private final FtpSettingsRepository repository;
    private final SecretCipher cipher;

    public FtpProperties current() {
        return repository.findById(FtpSettings.SINGLETON_ID).map(this::fromDatabase).orElseGet(this::copyOfDefaults);
    }

    public boolean isFromDatabase() {
        return repository.existsById(FtpSettings.SINGLETON_ID);
    }

    private FtpProperties fromDatabase(FtpSettings s) {
        FtpProperties p = copyOfDefaults();
        p.setEnabled(s.isEnabled());
        p.setHost(s.getHost());
        p.setPort(s.getPort());
        p.setUsername(s.getUsername());
        p.setPassword(decrypt(s.getPasswordEncrypted()));
        p.setSecure(s.isSecure());
        p.setRemoteDirectory(s.getRemoteDirectory());
        p.setFilePattern(s.getFilePattern());
        p.setFailureMailTo(s.getFailureMailTo());
        return p;
    }

    private String decrypt(String encrypted) {
        if (encrypted == null || encrypted.isBlank()) {
            return null;
        }
        try {
            return cipher.decrypt(encrypted);
        } catch (IllegalStateException e) {
            log.error("FTP password cannot be read: {}", e.getMessage());
            return null;
        }
    }

    private FtpProperties copyOfDefaults() {
        FtpProperties p = new FtpProperties();
        p.setEnabled(defaults.isEnabled());
        p.setHost(defaults.getHost());
        p.setPort(defaults.getPort());
        p.setUsername(defaults.getUsername());
        p.setPassword(defaults.getPassword());
        p.setSecure(defaults.isSecure());
        p.setRemoteDirectory(defaults.getRemoteDirectory());
        p.setFilePattern(defaults.getFilePattern());
        p.setLocalDirectory(defaults.getLocalDirectory());
        p.setFailureMailTo(defaults.getFailureMailTo());
        p.setMailFrom(defaults.getMailFrom());
        return p;
    }
}
