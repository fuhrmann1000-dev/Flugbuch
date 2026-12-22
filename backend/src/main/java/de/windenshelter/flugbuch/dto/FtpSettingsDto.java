package de.windenshelter.flugbuch.dto;

import java.time.Instant;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** FTP settings as shown to the admin (ticket #74). Never contains the password itself. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FtpSettingsDto {

    /** DATABASE or ENVIRONMENT. */
    private String source;
    private boolean enabled;
    private String host;
    private int port;
    private String username;
    private boolean passwordSet;
    private boolean secure;
    private String remoteDirectory;
    private String filePattern;
    private String failureMailTo;
    private Instant updatedAt;
    private String updatedBy;
    /** False if SETTINGS_ENCRYPTION_KEY is missing, so passwords cannot be saved. */
    private boolean encryptionAvailable;
}
