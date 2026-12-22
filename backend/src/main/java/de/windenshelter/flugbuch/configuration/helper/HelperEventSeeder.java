package de.windenshelter.flugbuch.configuration.helper;

import java.time.LocalDate;

import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import de.windenshelter.flugbuch.model.HelperEvent;
import de.windenshelter.flugbuch.model.HelperEventStatus;
import de.windenshelter.flugbuch.repository.HelperEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Creates the first two helper events on an empty database (ticket #66), so
 * sign-up works right after the deploy. From then on the organizer maintains
 * events in the app; this never runs again once any event exists.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@Order(4)
public class HelperEventSeeder implements CommandLineRunner {

    static final String HG_EVENT = "Flatlands HG 2027";
    static final String PG_EVENT = "GS Flatlands Altes Lager 2027";

    private final HelperEventRepository eventRepository;

    @Override
    public void run(String... args) {
        if (eventRepository.count() > 0) {
            return;
        }
        eventRepository.save(HelperEvent.builder()
                .name(HG_EVENT)
                .firstDay(LocalDate.of(2027, 7, 26))
                .lastDay(LocalDate.of(2027, 7, 30))
                .status(HelperEventStatus.OPEN)
                .build());
        eventRepository.save(HelperEvent.builder()
                .name(PG_EVENT)
                .firstDay(LocalDate.of(2027, 8, 2))
                .lastDay(LocalDate.of(2027, 8, 6))
                .status(HelperEventStatus.OPEN)
                .build());
        log.info("Created initial helper events {} and {}", HG_EVENT, PG_EVENT);
    }
}
