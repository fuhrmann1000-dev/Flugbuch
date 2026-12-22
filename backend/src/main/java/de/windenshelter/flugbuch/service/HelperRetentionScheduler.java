package de.windenshelter.flugbuch.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import de.windenshelter.flugbuch.model.Helper;
import de.windenshelter.flugbuch.model.HelperAvailability;
import de.windenshelter.flugbuch.model.HelperEvent;
import de.windenshelter.flugbuch.model.HelperEventStatus;
import de.windenshelter.flugbuch.repository.HelperAvailabilityRepository;
import de.windenshelter.flugbuch.repository.HelperConfirmationTokenRepository;
import de.windenshelter.flugbuch.repository.HelperEventRepository;
import de.windenshelter.flugbuch.repository.HelperRepository;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

/**
 * Deletes personal data of helper sign-ups once it is no longer needed
 * (ticket #66): nightly, for archived events whose last day lies more than
 * the retention period back, all sign-ups are removed. Helpers left without
 * any sign-up are deleted entirely, as are expired confirmation tokens.
 * The event itself (no personal data) stays.
 */
@Slf4j
@Component
public class HelperRetentionScheduler {

    private final HelperEventRepository eventRepository;
    private final HelperAvailabilityRepository availabilityRepository;
    private final HelperRepository helperRepository;
    private final HelperConfirmationTokenRepository tokenRepository;
    private final int retentionMonths;

    @Setter
    private Clock clock = Clock.systemDefaultZone();

    public HelperRetentionScheduler(HelperEventRepository eventRepository,
                                    HelperAvailabilityRepository availabilityRepository,
                                    HelperRepository helperRepository,
                                    HelperConfirmationTokenRepository tokenRepository,
                                    @Value("${helper.retention-months:6}") int retentionMonths) {
        this.eventRepository = eventRepository;
        this.availabilityRepository = availabilityRepository;
        this.helperRepository = helperRepository;
        this.tokenRepository = tokenRepository;
        this.retentionMonths = retentionMonths;
    }

    @Scheduled(cron = "${helper.retention-cron:0 15 3 * * *}")
    @Transactional
    public void deleteExpiredPersonalData() {
        LocalDate cutoff = LocalDate.now(clock).minusMonths(retentionMonths);
        for (HelperEvent event : eventRepository.findByStatusAndLastDayBefore(HelperEventStatus.ARCHIVED, cutoff)) {
            List<HelperAvailability> availabilities = availabilityRepository.findByEventOrderByDayAsc(event);
            if (!availabilities.isEmpty()) {
                availabilities.forEach(a -> a.getHelper().getAvailabilities().remove(a));
                availabilityRepository.deleteAll(availabilities);
                log.info("Retention: removed {} sign-ups of archived event {}", availabilities.size(), event.getName());
            }
        }
        availabilityRepository.flush();
        List<Helper> orphans = helperRepository.findWithoutAvailabilities();
        if (!orphans.isEmpty()) {
            helperRepository.deleteAll(orphans);
            log.info("Retention: deleted {} helpers without any sign-up", orphans.size());
        }
        tokenRepository.deleteAll(tokenRepository.findByExpiresAtBefore(Instant.now(clock)));
    }
}
