package de.windenshelter.flugbuch.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import de.windenshelter.flugbuch.model.PrintClientSettings;

@Repository
public interface PrintClientSettingsRepository extends JpaRepository<PrintClientSettings, Long> {
}
