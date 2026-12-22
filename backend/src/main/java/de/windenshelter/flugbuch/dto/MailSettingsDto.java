package de.windenshelter.flugbuch.dto;

import java.time.Instant;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** SMTP settings as shown to the admin (ticket #74). Never contains the password itself. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MailSettingsDto {

    /** DATABASE or ENVIRONMENT. */
    private String source;
    private String host;
    private int port;
    private String username;
    private boolean passwordSet;
    private boolean auth;
    private boolean starttls;
    private boolean ssl;
    private String fromAddress;
    private Instant updatedAt;
    private String updatedBy;
    private boolean encryptionAvailable;
}
