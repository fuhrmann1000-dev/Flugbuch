package de.windenshelter.flugbuch.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

import de.windenshelter.flugbuch.dto.HelperDayCoverageDto;
import de.windenshelter.flugbuch.dto.HelperEventDto;
import de.windenshelter.flugbuch.service.HelperEventService;

/** Access rules of {@link HelperEventController} (ticket #66). */
@SpringBootTest
class HelperEventControllerIntegrationTest {

    private static final String BASE_URL = "/api/v1/helper-events";
    private static final String BODY = """
            {"name":"Flatlands HG 2027","firstDay":"2027-07-26","lastDay":"2027-07-30","status":"OPEN"}""";

    @Autowired
    private WebApplicationContext context;
    @MockitoBean
    private HelperEventService service;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void open_isPublic() throws Exception {
        given(service.listOpen()).willReturn(List.of(HelperEventDto.builder().name("A").build()));

        mockMvc.perform(get(BASE_URL + "/open")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("A"));
    }

    @Test
    void list_withoutLogin_is401() throws Exception {
        mockMvc.perform(get(BASE_URL)).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "USER")
    void create_asUser_is403() throws Exception {
        mockMvc.perform(post(BASE_URL).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ORGANIZER")
    void organizer_canManageEvents() throws Exception {
        given(service.create(any())).willReturn(HelperEventDto.builder().id(5L).build());
        given(service.update(eq(5L), any())).willReturn(HelperEventDto.builder().id(5L).build());
        given(service.coverage(5L)).willReturn(List.of(HelperDayCoverageDto.builder().helperCount(2).build()));
        given(service.exportCsv(5L)).willReturn("x".getBytes());

        mockMvc.perform(get(BASE_URL)).andExpect(status().isOk());
        mockMvc.perform(post(BASE_URL).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(5));
        mockMvc.perform(put(BASE_URL + "/5").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk());
        mockMvc.perform(get(BASE_URL + "/5/coverage")).andExpect(jsonPath("$[0].helperCount").value(2));
        mockMvc.perform(get(BASE_URL + "/5/export")).andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"helfer-5.csv\""));
        mockMvc.perform(delete(BASE_URL + "/5")).andExpect(status().isNoContent());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void create_withoutName_is400() throws Exception {
        mockMvc.perform(post(BASE_URL).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstDay\":\"2027-07-26\",\"lastDay\":\"2027-07-30\",\"status\":\"OPEN\"}"))
                .andExpect(status().isBadRequest());
    }
}
