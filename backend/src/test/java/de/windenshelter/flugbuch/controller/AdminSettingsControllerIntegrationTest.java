package de.windenshelter.flugbuch.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import de.windenshelter.flugbuch.dto.ConnectionTestResultDto;
import de.windenshelter.flugbuch.dto.FtpSettingsDto;
import de.windenshelter.flugbuch.dto.MailSettingsDto;
import de.windenshelter.flugbuch.service.AdminSettingsService;

/** Only ADMIN reaches the connection settings (ticket #74). */
@SpringBootTest
class AdminSettingsControllerIntegrationTest {

    private static final String BASE = "/api/v1/admin/settings";

    @Autowired
    private WebApplicationContext context;
    @MockitoBean
    private AdminSettingsService service;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void anonymous_is401() throws Exception {
        mockMvc.perform(get(BASE + "/ftp")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = {"USER", "ORGANIZER"})
    void organizer_is403() throws Exception {
        mockMvc.perform(get(BASE + "/ftp")).andExpect(status().isForbidden());
        mockMvc.perform(get(BASE + "/mail")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin@x.de", roles = "ADMIN")
    void admin_canReadSaveTestAndReset() throws Exception {
        given(service.getFtp()).willReturn(FtpSettingsDto.builder().source("ENVIRONMENT").build());
        given(service.saveFtp(any(), eq("admin@x.de"))).willReturn(FtpSettingsDto.builder().source("DATABASE").build());
        given(service.resetFtp("admin@x.de")).willReturn(FtpSettingsDto.builder().source("ENVIRONMENT").build());
        given(service.testFtp()).willReturn(new ConnectionTestResultDto(true, "ok"));
        given(service.getMail()).willReturn(MailSettingsDto.builder().host("smtp").build());
        given(service.saveMail(any(), eq("admin@x.de"))).willReturn(MailSettingsDto.builder().host("smtp2").build());
        given(service.resetMail("admin@x.de")).willReturn(MailSettingsDto.builder().host("env").build());
        given(service.testMail(anyString())).willReturn(new ConnectionTestResultDto(false, "Authentication failed"));

        mockMvc.perform(get(BASE + "/ftp")).andExpect(jsonPath("$.source").value("ENVIRONMENT"));
        mockMvc.perform(put(BASE + "/ftp").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true,\"host\":\"h\",\"port\":21,\"remoteDirectory\":\"/\",\"filePattern\":\".*\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.source").value("DATABASE"));
        mockMvc.perform(delete(BASE + "/ftp")).andExpect(jsonPath("$.source").value("ENVIRONMENT"));
        mockMvc.perform(post(BASE + "/ftp/test")).andExpect(jsonPath("$.ok").value(true));
        mockMvc.perform(get(BASE + "/mail")).andExpect(jsonPath("$.host").value("smtp"));
        mockMvc.perform(put(BASE + "/mail").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"host\":\"smtp2\",\"port\":587}"))
                .andExpect(jsonPath("$.host").value("smtp2"));
        mockMvc.perform(delete(BASE + "/mail")).andExpect(jsonPath("$.host").value("env"));
        mockMvc.perform(post(BASE + "/mail/test").contentType(MediaType.APPLICATION_JSON).content("{\"to\":\"a@b.de\"}"))
                .andExpect(jsonPath("$.ok").value(false));
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void invalidPort_is400() throws Exception {
        mockMvc.perform(put(BASE + "/ftp").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"host\":\"h\",\"port\":0,\"remoteDirectory\":\"/\",\"filePattern\":\".*\"}"))
                .andExpect(status().isBadRequest());
    }
}
