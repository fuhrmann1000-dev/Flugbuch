package de.windenshelter.flugbuch.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import de.windenshelter.flugbuch.model.MailSettings;

@Repository
public interface MailSettingsRepository extends JpaRepository<MailSettings, Long> {
}
