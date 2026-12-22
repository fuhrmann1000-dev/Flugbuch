package de.windenshelter.flugbuch.configuration.ftp;

import java.nio.file.Path;

/**
 * A remote file that was downloaded because it is new or its content
 * changed since the last successful import.
 *
 * @param remoteName file name on the FTP server
 * @param sha256     hex SHA-256 of the downloaded content
 * @param localPath  where the copy was stored on the import volume
 */
public record FetchedFile(String remoteName, String sha256, Path localPath) {
}
