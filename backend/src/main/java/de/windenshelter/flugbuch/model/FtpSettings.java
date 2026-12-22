package de.windenshelter.flugbuch.model;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** FTP access for the Schleppkladde import, maintained by the admin (ticket #74). Single row, id 1. */
@Entity
@Table(name = "ftp_settings")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FtpSettings {

    public static final long SINGLETON_ID = 1L;

    @Id
    private Long id;

    private boolean enabled;
    private String host;
    private int port;
    private String username;
    /** AES-GCM encrypted, see SecretCipher; never plain text. */
    @Column(length = 1000)
    private String passwordEncrypted;
    private boolean secure;
    private String remoteDirectory;
    private String filePattern;
    private String failureMailTo;

    private Instant updatedAt;
    private String updatedBy;
}
