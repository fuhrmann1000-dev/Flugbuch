package de.windenshelter.flugbuch.configuration.ftp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.apache.commons.net.ftp.FTPClient;
import org.apache.commons.net.ftp.FTPFile;
import org.apache.commons.net.ftp.FTPSClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.windenshelter.flugbuch.service.FtpDownloadException;

/** Drives the fetcher against a mocked Commons Net client: no network needed. */
class CommonsNetFtpFileFetcherTest {

    @TempDir
    Path tempDir;

    private final FtpProperties properties = new FtpProperties();
    private FTPClient client;
    private CommonsNetFtpFileFetcher fetcher;

    @BeforeEach
    void setUp() {
        properties.setHost("ftp.example.org");
        properties.setUsername("user");
        properties.setPassword("secret");
        properties.setRemoteDirectory("/berichte");
        properties.setLocalDirectory(tempDir.toString());
        useClient(mock(FTPSClient.class));
    }

    private void useClient(FTPClient mockClient) {
        client = mockClient;
        FtpSettingsProvider provider = mock(FtpSettingsProvider.class);
        when(provider.current()).thenReturn(properties);
        fetcher = new CommonsNetFtpFileFetcher(provider) {
            @Override
            protected FTPClient createClient(FtpProperties ignored) {
                return client;
            }
        };
    }

    private void loginOk() throws IOException {
        when(client.getReplyCode()).thenReturn(220);
        when(client.login("user", "secret")).thenReturn(true);
        when(client.isConnected()).thenReturn(true);
        when(client.getReplyString()).thenReturn("226 ok");
    }

    private static FTPFile remote(String name, int type) {
        FTPFile f = new FTPFile();
        f.setName(name);
        f.setType(type);
        return f;
    }

    private void serve(String remotePath, String content) throws IOException {
        doAnswer(inv -> {
            inv.getArgument(1, OutputStream.class).write(content.getBytes(StandardCharsets.UTF_8));
            return true;
        }).when(client).retrieveFile(eq(remotePath), any(OutputStream.class));
    }

    @Test
    void downloadsMatchingFilesOnly_andSkipsThemOnceProcessed() throws IOException {
        loginOk();
        when(client.listFiles("/berichte")).thenReturn(new FTPFile[] {
                remote("2027-07-26.csv", FTPFile.FILE_TYPE),
                remote("notiz.txt", FTPFile.FILE_TYPE),
                remote("archiv", FTPFile.DIRECTORY_TYPE),
                null });
        serve("/berichte/2027-07-26.csv", "Datum;Startzeit\n");

        List<FetchedFile> first = fetcher.fetchNewFiles();

        assertThat(first).hasSize(1);
        FetchedFile file = first.getFirst();
        assertThat(file.remoteName()).isEqualTo("2027-07-26.csv");
        assertThat(Files.readString(file.localPath())).isEqualTo("Datum;Startzeit\n");
        verify((FTPSClient) client).execPROT("P");
        verify(client).logout();

        fetcher.markProcessed(file);
        assertThat(fetcher.fetchNewFiles()).isEmpty();
    }

    @Test
    void changedContent_isFetchedAgain() throws IOException {
        loginOk();
        when(client.listFiles("/berichte")).thenReturn(new FTPFile[] {remote("tag.csv", FTPFile.FILE_TYPE)});
        serve("/berichte/tag.csv", "v1");
        fetcher.markProcessed(fetcher.fetchNewFiles().getFirst());

        serve("/berichte/tag.csv", "v2");

        assertThat(fetcher.fetchNewFiles()).hasSize(1);
    }

    @Test
    void emptyDirectory_returnsEmptyList() throws IOException {
        loginOk();
        when(client.listFiles("/berichte")).thenReturn(new FTPFile[0]);

        assertThat(fetcher.fetchNewFiles()).isEmpty();
    }

    @Test
    void plainFtp_doesNotNegotiateTls() throws IOException {
        properties.setSecure(false);
        useClient(mock(FTPClient.class));
        loginOk();
        when(client.listFiles("/berichte")).thenReturn(new FTPFile[0]);

        assertThat(fetcher.fetchNewFiles()).isEmpty();
    }

    @Test
    void refusedConnection_throws() throws IOException {
        when(client.getReplyCode()).thenReturn(421);

        assertThatThrownBy(fetcher::fetchNewFiles).isInstanceOf(FtpDownloadException.class)
                .hasMessageContaining("421");
        verify(client, never()).login(anyString(), anyString());
    }

    @Test
    void failedLogin_throws() throws IOException {
        when(client.getReplyCode()).thenReturn(220);
        when(client.login("user", "secret")).thenReturn(false);

        assertThatThrownBy(fetcher::fetchNewFiles).hasMessageContaining("login failed");
    }

    @Test
    void listingFails_throws() throws IOException {
        loginOk();
        when(client.listFiles("/berichte")).thenReturn(null);

        assertThatThrownBy(fetcher::fetchNewFiles).hasMessageContaining("did not list");
    }

    @Test
    void downloadFails_throws() throws IOException {
        loginOk();
        when(client.listFiles("/berichte")).thenReturn(new FTPFile[] {remote("a.csv", FTPFile.FILE_TYPE)});
        when(client.retrieveFile(anyString(), any(OutputStream.class))).thenReturn(false);

        assertThatThrownBy(fetcher::fetchNewFiles).hasMessageContaining("did not return /berichte/a.csv");
    }

    @Test
    void networkError_isWrapped_andDisconnectErrorIgnored() throws IOException {
        doThrow(new IOException("Connection timed out")).when(client).connect(anyString(), anyInt());
        when(client.isConnected()).thenReturn(true);
        doThrow(new IOException("already closed")).when(client).logout();

        assertThatThrownBy(fetcher::fetchNewFiles).isInstanceOf(FtpDownloadException.class)
                .hasMessageContaining("Connection timed out");
    }

    @Test
    void realClientFactory_buildsFtpsOrPlainClient() {
        CommonsNetFtpFileFetcher real = new CommonsNetFtpFileFetcher(mock(FtpSettingsProvider.class));
        assertThat(real.createClient(properties)).isInstanceOf(FTPSClient.class);
        properties.setSecure(false);
        assertThat(real.createClient(properties)).isNotInstanceOf(FTPSClient.class);
    }

    @Test
    void testConnection_countsMatchingFilesWithoutDownloading() throws IOException {
        loginOk();
        when(client.listFiles("/berichte")).thenReturn(new FTPFile[] {
                remote("a.csv", FTPFile.FILE_TYPE), remote("b.CSV", FTPFile.FILE_TYPE), remote("x.txt", FTPFile.FILE_TYPE)});

        assertThat(fetcher.testConnection()).isEqualTo(2);
        verify(client, never()).retrieveFile(anyString(), any(OutputStream.class));
    }

    @Test
    void testConnection_withoutHost_throws() {
        properties.setHost("");

        assertThatThrownBy(fetcher::testConnection).hasMessageContaining("No FTP host");
    }

    @Test
    void testConnection_networkError_isWrapped() throws IOException {
        doThrow(new IOException("timed out")).when(client).connect(anyString(), anyInt());

        assertThatThrownBy(fetcher::testConnection).isInstanceOf(FtpDownloadException.class)
                .hasMessageContaining("timed out");
    }

    @Test
    void helpers() {
        assertThat(CommonsNetFtpFileFetcher.remotePath("/", "a.csv")).isEqualTo("/a.csv");
        assertThat(CommonsNetFtpFileFetcher.remotePath("/x", "a.csv")).isEqualTo("/x/a.csv");
        assertThat(CommonsNetFtpFileFetcher.remotePath("", "a.csv")).isEqualTo("a.csv");
        assertThat(CommonsNetFtpFileFetcher.safeFileName("../ä b.csv")).isEqualTo(".._ä_b.csv".replace("ä", "_"));
    }
}
