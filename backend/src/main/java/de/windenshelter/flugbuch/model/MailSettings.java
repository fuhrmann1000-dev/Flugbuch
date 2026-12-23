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

/** SMTP access for outgoing mail, maintained by the admin (ticket #74). Single row, id 1. */
@Entity
@Table(name = "mail_settings")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MailSettings {

    public static final long SINGLETON_ID = 1L;

    @Id
    private Long id;

    private String host;
    private int port;
    private String username;
    /** AES-GCM encrypted, see SecretCipher; never plain text. */
    @Column(length = 1000)
    private String passwordEncrypted;
    private boolean auth;
    private boolean starttls;
    /** Column renamed: SSL is a reserved word in MySQL, so "ssl" broke the table creation. */
    @Column(name = "use_ssl")
    private boolean ssl;
    /** Sender of every mail; empty keeps the sender each mail sets itself. */
    private String fromAddress;

    private Instant updatedAt;
    private String updatedBy;
}
