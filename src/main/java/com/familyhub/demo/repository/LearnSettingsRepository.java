package com.familyhub.demo.repository;

import com.familyhub.demo.model.LearnSettings;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/** Each family's Learn settings, keyed by family id. */
public interface LearnSettingsRepository extends JpaRepository<LearnSettings, UUID> {
}
