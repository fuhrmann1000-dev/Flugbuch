package de.windenshelter.flugbuch.dto;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * What any visitor may see about a confirmed helper: first name, skills and
 * days per event. Never last name, phone or email - see {@link HelperAdminDto}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HelperPublicDto {

    private String firstName;
    private String skills;
    private List<HelperEventDaysDto> events;
}
