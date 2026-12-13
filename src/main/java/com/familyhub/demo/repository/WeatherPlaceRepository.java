package com.familyhub.demo.repository;

import com.familyhub.demo.model.WeatherPlace;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** A family's saved weather places. */
public interface WeatherPlaceRepository extends JpaRepository<WeatherPlace, UUID> {
    /** Oldest first, so places keep the order they were added in. */
    List<WeatherPlace> findByFamilyIdOrderByCreatedAtAsc(UUID familyId);

    /** One place, only when it belongs to the family. */
    Optional<WeatherPlace> findByIdAndFamilyId(UUID id, UUID familyId);

    void deleteByFamilyId(UUID familyId);
}
