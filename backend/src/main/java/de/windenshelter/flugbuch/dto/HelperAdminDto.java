package de.windenshelter.flugbuch.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Full helper record including contact details - ORGANIZER and ADMIN only. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HelperAdminDto {

    private Long id;
    private String firstName;
    private String lastName;
    private String phone;
    private String email;
    private String skills;
    private List<HelperEventDaysDto> events;
}
