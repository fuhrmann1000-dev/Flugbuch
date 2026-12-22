package de.windenshelter.flugbuch.dto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * The days a helper is available at one event. In a registration an empty
 * {@code dates} list withdraws the helper from that event.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HelperEventDaysDto {

    @NotNull
    private Long eventId;

    /** Filled in responses only. */
    private String eventName;

    @NotNull
    @Builder.Default
    private List<LocalDate> dates = new ArrayList<>();
}
