package de.windenshelter.flugbuch.configuration.ftp;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import lombok.Data;

/**
 * Binds the {@code ftp.*} keys from {@code application.yml}. The actual
 * values come from environment variables in production (see
 * docker-compose.prod.yml); this class only knows the property names.
 *
 * The import is off unless {@code enabled} is true, so staging and local
 * development never fetch real flight data (ticket #69).
 */
@Data
@Component
@ConfigurationProperties(prefix = "ftp")
public class FtpProperties {

    /** Master switch: only production sets FTP_ENABLED=true. */
    private boolean enabled;
    private String host;
    private int port = 21;
    private String username;
    private String password;
    /** Explicit FTPS (AUTH TLS + PROT P) with certificate and hostname check. */
    private boolean secure = true;
    /** Directory on the server that holds the daily reports. */
    private String remoteDirectory = "/";
    /** Regular expression a remote file name must match to be imported. */
    private String filePattern = "(?i).+\\.csv";
    private String localDirectory = "/app/import";
    /** Recipient of the failure mail after the last retry; empty disables the mail. */
    private String failureMailTo;
    private String mailFrom;
}
