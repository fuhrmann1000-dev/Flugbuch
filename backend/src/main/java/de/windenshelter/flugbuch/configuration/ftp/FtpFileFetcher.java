package de.windenshelter.flugbuch.configuration.ftp;

import java.util.List;

/**
 * Fetches the daily flight log reports from the Schleppkladde FTP account
 * and stores them on the local import volume.
 *
 * Kept as an interface, separate from the real network call, so the
 * scheduler can be unit-tested with a fake instead of a real FTP server.
 */
public interface FtpFileFetcher {

    /**
     * Lists the remote directory and downloads every matching file that has
     * not been imported yet in exactly this version. An empty directory is
     * normal on days without flights and yields an empty list.
     *
     * @throws de.windenshelter.flugbuch.service.FtpDownloadException if the
     *         connection, TLS handshake, login, listing or a download fails
     */
    List<FetchedFile> fetchNewFiles();

    /**
     * Logs in and lists the directory without downloading or importing anything.
     *
     * @return number of files matching the file pattern
     * @throws de.windenshelter.flugbuch.service.FtpDownloadException with a readable reason
     */
    int testConnection();

    /** Records a file as imported, so the same content is skipped next time. */
    void markProcessed(FetchedFile file);
}
