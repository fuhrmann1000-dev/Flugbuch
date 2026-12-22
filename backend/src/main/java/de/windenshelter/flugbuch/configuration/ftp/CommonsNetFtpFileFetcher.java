package de.windenshelter.flugbuch.configuration.ftp;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;

import org.apache.commons.net.ftp.FTPClient;
import org.apache.commons.net.ftp.FTPFile;
import org.apache.commons.net.ftp.FTPReply;
import org.apache.commons.net.ftp.FTPSClient;
import org.apache.commons.net.util.TrustManagerUtils;
import org.springframework.stereotype.Component;

import de.windenshelter.flugbuch.service.FtpDownloadException;
import lombok.extern.slf4j.Slf4j;

/**
 * Real FTP/FTPS implementation based on Apache Commons Net (ticket #69).
 *
 * In secure mode it uses explicit FTPS (AUTH TLS), protects the data
 * channel (PROT P), validates the certificate chain against the JVM trust
 * store and checks the host name. Commons Net's own default trust manager
 * only checks the validity dates, which is why it is replaced here.
 */
@Slf4j
@Component
public class CommonsNetFtpFileFetcher implements FtpFileFetcher {

    private static final DateTimeFormatter LOCAL_FILE_PREFIX = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss");

    private final FtpProperties ftpProperties;

    public CommonsNetFtpFileFetcher(FtpProperties ftpProperties) {
        this.ftpProperties = ftpProperties;
    }

    @Override
    public List<FetchedFile> fetchNewFiles() {
        FTPClient ftpClient = createClient();
        try {
            connectAndLogin(ftpClient);
            return downloadNewFiles(ftpClient);
        } catch (IOException e) {
            throw new FtpDownloadException(
                    "Could not fetch flight log reports from FTP server " + ftpProperties.getHost()
                            + ": " + e.getMessage(), e);
        } finally {
            disconnectQuietly(ftpClient);
        }
    }

    @Override
    public void markProcessed(FetchedFile file) {
        registry().markProcessed(file.remoteName(), file.sha256());
    }

    /** Overridable so tests can hand in a mocked client. */
    protected FTPClient createClient() {
        if (!ftpProperties.isSecure()) {
            return new FTPClient();
        }
        FTPSClient client = new FTPSClient(false);
        try {
            client.setTrustManager(TrustManagerUtils.getDefaultTrustManager(null));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("JVM trust store not available", e);
        }
        client.setEndpointCheckingEnabled(true);
        return client;
    }

    private void connectAndLogin(FTPClient ftpClient) throws IOException {
        ftpClient.setConnectTimeout(30_000);
        ftpClient.setDefaultTimeout(30_000);
        ftpClient.connect(ftpProperties.getHost(), ftpProperties.getPort());
        int replyCode = ftpClient.getReplyCode();
        if (!FTPReply.isPositiveCompletion(replyCode)) {
            throw new FtpDownloadException(
                    "FTP server " + ftpProperties.getHost() + " refused the connection (reply code " + replyCode + ")");
        }

        if (!ftpClient.login(ftpProperties.getUsername(), ftpProperties.getPassword())) {
            throw new FtpDownloadException("FTP login failed for user '" + ftpProperties.getUsername() + "'");
        }

        if (ftpClient instanceof FTPSClient ftpsClient) {
            // Encrypt the data channel too, not only the login.
            ftpsClient.execPBSZ(0);
            ftpsClient.execPROT("P");
        }

        // Passive mode: the client opens the data connection, which is what
        // works through NAT and firewalls.
        ftpClient.enterLocalPassiveMode();
        ftpClient.setFileType(FTPClient.BINARY_FILE_TYPE);
    }

    private List<FetchedFile> downloadNewFiles(FTPClient ftpClient) throws IOException {
        String directory = ftpProperties.getRemoteDirectory();
        FTPFile[] remoteFiles = ftpClient.listFiles(directory);
        if (remoteFiles == null) {
            throw new FtpDownloadException("FTP server did not list " + directory
                    + " (reply: " + ftpClient.getReplyString().trim() + ")");
        }

        Pattern pattern = Pattern.compile(ftpProperties.getFilePattern());
        ProcessedFileRegistry registry = registry();
        Path localDirectory = Path.of(ftpProperties.getLocalDirectory());
        Files.createDirectories(localDirectory);

        List<FetchedFile> fetched = new ArrayList<>();
        for (FTPFile remoteFile : remoteFiles) {
            if (remoteFile == null || !remoteFile.isFile() || !pattern.matcher(remoteFile.getName()).matches()) {
                continue;
            }
            String name = remoteFile.getName();
            byte[] content = download(ftpClient, remotePath(directory, name));
            String sha256 = sha256(content);
            if (registry.isProcessed(name, sha256)) {
                log.info("FTP report {} unchanged since last import, skipping", name);
                continue;
            }
            Path localFile = localDirectory.resolve(
                    LocalDateTime.now().format(LOCAL_FILE_PREFIX) + "_" + safeFileName(name));
            Files.write(localFile, content);
            log.info("Downloaded FTP report {} ({} bytes) to {}", name, content.length, localFile);
            fetched.add(new FetchedFile(name, sha256, localFile));
        }
        return fetched;
    }

    private byte[] download(FTPClient ftpClient, String remotePath) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ftpClient.retrieveFile(remotePath, out)) {
            throw new FtpDownloadException("FTP server did not return " + remotePath
                    + " (reply: " + ftpClient.getReplyString().trim() + ")");
        }
        return out.toByteArray();
    }

    private ProcessedFileRegistry registry() {
        return new ProcessedFileRegistry(Path.of(ftpProperties.getLocalDirectory()));
    }

    static String remotePath(String directory, String name) {
        if (directory == null || directory.isBlank()) {
            return name;
        }
        return directory.endsWith("/") ? directory + name : directory + "/" + name;
    }

    static String safeFileName(String name) {
        return name.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private void disconnectQuietly(FTPClient ftpClient) {
        if (ftpClient.isConnected()) {
            try {
                ftpClient.logout();
                ftpClient.disconnect();
            } catch (IOException e) {
                log.warn("Error while disconnecting from FTP server {}: {}", ftpProperties.getHost(), e.getMessage());
            }
        }
    }
}
