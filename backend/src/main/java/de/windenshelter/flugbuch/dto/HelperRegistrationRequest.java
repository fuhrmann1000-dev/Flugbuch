package de.windenshelter.flugbuch.dto;

import java.util.ArrayList;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

/**
 * Body for {@code POST /api/v1/helpers/register} - the single public
 * create-or-update form. Whether this creates a new helper or updates an
 * existing one is decided by {@code HelperService} based on the email.
 *
 * {@link #events} lists the events this submission changes (ticket #66):
 * events not listed keep the helper's days as they are.
 */
@Data
public class HelperRegistrationRequest {

    @NotBlank
    private String firstName;

    @NotBlank
    private String lastName;

    @NotBlank
    private String phone;

    @NotBlank
    @Email
    private String email;

    /** Free-text list of skills, e.g. "winch driver, retrieval, radio". */
    private String skills;

    @NotEmpty
    @Valid
    private List<HelperEventDaysDto> events = new ArrayList<>();
}
