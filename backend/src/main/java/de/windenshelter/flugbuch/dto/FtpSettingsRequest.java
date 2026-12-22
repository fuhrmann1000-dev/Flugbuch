package de.windenshelter.flugbuch.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** Body for saving the FTP settings. {@code password} null or empty keeps the stored one. */
@Data
public class FtpSettingsRequest {

    private boolean enabled;
    @Size(max = 255)
    private String host;
    @Min(1)
    @Max(65535)
    private int port = 21;
    @Size(max = 255)
    private String username;
    @Size(max = 255)
    private String password;
    private boolean secure = true;
    @NotBlank
    @Size(max = 255)
    private String remoteDirectory = "/";
    @NotBlank
    @Size(max = 255)
    private String filePattern = "(?i).+\\.csv";
    @Email
    @Size(max = 255)
    private String failureMailTo;
}
