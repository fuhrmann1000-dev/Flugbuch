package de.windenshelter.flugbuch.configuration.mail;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import de.windenshelter.flugbuch.configuration.settings.SecretCipher;
import de.windenshelter.flugbuch.model.MailSettings;
import de.windenshelter.flugbuch.repository.MailSettingsRepository;
import lombok.extern.slf4j.Slf4j;

/**
 * Effective SMTP settings (ticket #74): the admin's values from the database
 * if there are any, otherwise {@code spring.mail.*} from the environment.
 */
@Slf4j
@Component
public class MailSettingsProvider {

    private final MailSettingsRepository repository;
    private final SecretCipher cipher;
    private final EffectiveMailSettings defaults;

    public MailSettingsProvider(MailSettingsRepository repository, SecretCipher cipher,
                                @Value("${spring.mail.host:localhost}") String host,
                                @Value("${spring.mail.port:25}") int port,
                                @Value("${spring.mail.username:}") String username,
                                @Value("${spring.mail.password:}") String password,
                                @Value("${spring.mail.properties.mail.smtp.auth:false}") boolean auth,
                                @Value("${spring.mail.properties.mail.smtp.starttls.enable:false}") boolean starttls,
                                @Value("${spring.mail.properties.mail.smtp.ssl.enable:false}") boolean ssl) {
        this.repository = repository;
        this.cipher = cipher;
        this.defaults = new EffectiveMailSettings(host, port, username, password, auth, starttls, ssl, null);
    }

    public EffectiveMailSettings current() {
        return repository.findById(MailSettings.SINGLETON_ID).map(this::fromDatabase).orElse(defaults);
    }

    public EffectiveMailSettings defaults() {
        return defaults;
    }

    public boolean isFromDatabase() {
        return repository.existsById(MailSettings.SINGLETON_ID);
    }

    private EffectiveMailSettings fromDatabase(MailSettings s) {
        String password = null;
        if (s.getPasswordEncrypted() != null && !s.getPasswordEncrypted().isBlank()) {
            try {
                password = cipher.decrypt(s.getPasswordEncrypted());
            } catch (IllegalStateException e) {
                log.error("SMTP password cannot be read: {}", e.getMessage());
            }
        }
        return new EffectiveMailSettings(s.getHost(), s.getPort(), s.getUsername(), password,
                s.isAuth(), s.isStarttls(), s.isSsl(), s.getFromAddress());
    }
}
