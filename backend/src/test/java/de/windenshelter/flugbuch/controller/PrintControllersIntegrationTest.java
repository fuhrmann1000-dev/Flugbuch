package de.windenshelter.flugbuch.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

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

import de.windenshelter.flugbuch.model.PrintCategory;
import de.windenshelter.flugbuch.model.PrintClientSettings;
import de.windenshelter.flugbuch.model.PrintJob;
import de.windenshelter.flugbuch.service.PrintClientSettingsService;
import de.windenshelter.flugbuch.service.PrintJobService;

/** Token-protected print computer API and admin-only print settings (ticket #68). */
@SpringBootTest
class PrintControllersIntegrationTest {

    @Autowired
    private WebApplicationContext context;
    @MockitoBean
    private PrintClientSettingsService settingsService;
    @MockitoBean
    private PrintJobService printJobService;

    private MockMvc mockMvc;

    private static PrintJob job() {
        return PrintJob.builder().id(7L).flightDate(LocalDate.of(2027, 7, 26)).category(PrintCategory.UL)
                .fileName("f.pdf").flightCount(3).createdAt(Instant.now()).build();
    }

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void printClient_withoutValidToken_is401() throws Exception {
        given(settingsService.verifyAndTouch(any())).willReturn(false);

        mockMvc.perform(get("/api/v1/print-client/jobs")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/print-client/jobs").header("X-Print-Token", "falsch"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void printClient_withToken_listsDownloadsAndConfirms() throws Exception {
        given(settingsService.verifyAndTouch("gut")).willReturn(true);
        given(printJobService.pending()).willReturn(List.of(job()));
        given(printJobService.pdf(7L)).willReturn("%PDF".getBytes());

        mockMvc.perform(get("/api/v1/print-client/jobs").header("X-Print-Token", "gut"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(7))
                .andExpect(jsonPath("$[0].title").value("Flugbuch UL"));
        mockMvc.perform(get("/api/v1/print-client/jobs/7/pdf").header("X-Print-Token", "gut"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/print-client/jobs/7/printed").header("X-Print-Token", "gut"))
                .andExpect(status().isNoContent());
    }

    @Test
    @WithMockUser(roles = "ORGANIZER")
    void adminPrint_asOrganizer_is403() throws Exception {
        mockMvc.perform(get("/api/v1/admin/print/settings")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "admin@x.de", roles = "ADMIN")
    void adminPrint_settingsTokenJobsReprint() throws Exception {
        PrintClientSettings settings = PrintClientSettings.builder().enabled(true).failureMailTo("a@b.de")
                .tokenHash("h").build();
        given(settingsService.get()).willReturn(settings);
        given(settingsService.save(eq(true), eq("a@b.de"), eq("admin@x.de"))).willReturn(settings);
        given(settingsService.newToken("admin@x.de")).willReturn("neu");
        given(printJobService.recent()).willReturn(List.of(job()));
        given(printJobService.createJobs(LocalDate.of(2027, 7, 26))).willReturn(List.of(job()));

        mockMvc.perform(get("/api/v1/admin/print/settings")).andExpect(jsonPath("$.tokenSet").value(true));
        mockMvc.perform(put("/api/v1/admin/print/settings").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true,\"failureMailTo\":\"a@b.de\"}"))
                .andExpect(jsonPath("$.enabled").value(true));
        mockMvc.perform(post("/api/v1/admin/print/token")).andExpect(jsonPath("$.token").value("neu"));
        mockMvc.perform(get("/api/v1/admin/print/jobs")).andExpect(jsonPath("$[0].flightCount").value(3));
        mockMvc.perform(post("/api/v1/admin/print/jobs").param("date", "2027-07-26"))
                .andExpect(jsonPath("$[0].category").value("UL"));
    }
}
