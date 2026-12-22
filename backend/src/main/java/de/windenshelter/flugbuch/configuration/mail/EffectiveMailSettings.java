package de.windenshelter.flugbuch.configuration.mail;

/** SMTP values in effect right now (database or environment), see {@link MailSettingsProvider}. */
public record EffectiveMailSettings(String host, int port, String username, String password,
                                    boolean auth, boolean starttls, boolean ssl, String fromAddress) {
}
