package de.windenshelter.flugbuch.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import de.windenshelter.flugbuch.model.Helper;

/** Data access for confirmed {@link Helper} entries. */
@Repository
public interface HelperRepository extends JpaRepository<Helper, Long> {

    Optional<Helper> findByEmail(String email);

    /** Helpers without a single day at any event (left over after the retention job). */
    @Query("select h from Helper h where h.availabilities is empty")
    List<Helper> findWithoutAvailabilities();
}
