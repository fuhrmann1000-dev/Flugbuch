package de.windenshelter.flugbuch.controller;

import java.security.Principal;
import java.util.Map;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import de.windenshelter.flugbuch.dto.ConnectionTestResultDto;
import de.windenshelter.flugbuch.dto.FtpSettingsDto;
import de.windenshelter.flugbuch.dto.FtpSettingsRequest;
import de.windenshelter.flugbuch.dto.MailSettingsDto;
import de.windenshelter.flugbuch.dto.MailSettingsRequest;
import de.windenshelter.flugbuch.service.AdminSettingsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** Connection settings for FTP and mail (ticket #74). ADMIN only, see SecurityConfig. */
@RestController
@RequestMapping("/api/v1/admin/settings")
@RequiredArgsConstructor
public class AdminSettingsController {

    private final AdminSettingsService service;

    @GetMapping("/ftp")
    public FtpSettingsDto getFtp() {
        return service.getFtp();
    }

    @PutMapping("/ftp")
    public FtpSettingsDto saveFtp(@Valid @RequestBody FtpSettingsRequest request, Principal principal) {
        return service.saveFtp(request, principal.getName());
    }

    @DeleteMapping("/ftp")
    public FtpSettingsDto resetFtp(Principal principal) {
        return service.resetFtp(principal.getName());
    }

    @PostMapping("/ftp/test")
    public ConnectionTestResultDto testFtp() {
        return service.testFtp();
    }

    @GetMapping("/mail")
    public MailSettingsDto getMail() {
        return service.getMail();
    }

    @PutMapping("/mail")
    public MailSettingsDto saveMail(@Valid @RequestBody MailSettingsRequest request, Principal principal) {
        return service.saveMail(request, principal.getName());
    }

    @DeleteMapping("/mail")
    public MailSettingsDto resetMail(Principal principal) {
        return service.resetMail(principal.getName());
    }

    @PostMapping("/mail/test")
    public ConnectionTestResultDto testMail(@RequestBody Map<String, String> body) {
        return service.testMail(body.get("to"));
    }
}
