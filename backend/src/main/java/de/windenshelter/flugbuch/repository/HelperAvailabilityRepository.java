package de.windenshelter.flugbuch.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import de.windenshelter.flugbuch.model.HelperAvailability;
import de.windenshelter.flugbuch.model.HelperEvent;

/** Data access for {@link HelperAvailability}. */
@Repository
public interface HelperAvailabilityRepository extends JpaRepository<HelperAvailability, Long> {

    List<HelperAvailability> findByEventOrderByDayAsc(HelperEvent event);

    long countByEvent(HelperEvent event);
}
