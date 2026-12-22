package de.windenshelter.flugbuch.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import de.windenshelter.flugbuch.model.HelperEvent;
import de.windenshelter.flugbuch.model.HelperEventStatus;

/** Data access for {@link HelperEvent}. */
@Repository
public interface HelperEventRepository extends JpaRepository<HelperEvent, Long> {

    List<HelperEvent> findAllByOrderByFirstDayAsc();

    List<HelperEvent> findByStatusInOrderByFirstDayAsc(List<HelperEventStatus> statuses);

    List<HelperEvent> findByStatusAndLastDayBefore(HelperEventStatus status, LocalDate day);

    Optional<HelperEvent> findFirstByNameIgnoreCase(String name);
}
