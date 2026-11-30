package com.familyhub.demo.repository;

import com.familyhub.demo.model.GameSettings;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/** A family's game settings, by family id. */
public interface GameSettingsRepository extends JpaRepository<GameSettings, UUID> {
}
