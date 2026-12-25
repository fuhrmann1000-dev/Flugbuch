package de.windenshelter.flugbuch.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import de.windenshelter.flugbuch.model.PrintClientSettings;
import de.windenshelter.flugbuch.repository.PrintClientSettingsRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Settings of the daily printout and the token of the print computer
 * (ticket #68). The token is generated here, shown to the admin once and
 * stored only as SHA-256 hash.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PrintClientSettingsService {

    private final PrintClientSettingsRepository repository;
    private final SecureRandom random = new SecureRandom();

    @Transactional(readOnly = true)
    public PrintClientSettings get() {
        return repository.findById(PrintClientSettings.SINGLETON_ID)
                .orElseGet(() -> PrintClientSettings.builder().id(PrintClientSettings.SINGLETON_ID).build());
    }

    @Transactional
    public PrintClientSettings save(boolean enabled, String failureMailTo, String user) {
        PrintClientSettings settings = get();
        settings.setEnabled(enabled);
        settings.setFailureMailTo(failureMailTo == null || failureMailTo.isBlank() ? null : failureMailTo.trim());
        log.info("Print settings changed by {} (enabled {})", user, enabled);
        return repository.save(settings);
    }

    /** Creates a new token, replacing the old one. Returns the token in plain text - the only time it exists. */
    @Transactional
    public String newToken(String user) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        PrintClientSettings settings = get();
        settings.setTokenHash(hash(token));
        repository.save(settings);
        log.info("New print computer token created by {}", user);
        return token;
    }

    /** Checks a token from the print computer and records when it was last seen. */
    @Transactional
    public boolean verifyAndTouch(String token) {
        if (token == null || token.isBlank()) {
            return false;
        }
        PrintClientSettings settings = get();
        if (settings.getTokenHash() == null) {
            return false;
        }
        boolean ok = MessageDigest.isEqual(
                settings.getTokenHash().getBytes(StandardCharsets.US_ASCII),
                hash(token).getBytes(StandardCharsets.US_ASCII));
        if (ok) {
            settings.setLastSeenAt(Instant.now());
            repository.save(settings);
        }
        return ok;
    }

    static String hash(String token) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
