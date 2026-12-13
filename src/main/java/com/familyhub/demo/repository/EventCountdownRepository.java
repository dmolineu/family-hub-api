package com.familyhub.demo.repository;

import com.familyhub.demo.model.EventCountdown;
import com.familyhub.demo.model.Family;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EventCountdownRepository extends JpaRepository<EventCountdown, UUID> {
    List<EventCountdown> findByFamilyAndTargetDateGreaterThanEqualOrderByTargetDateAsc(Family family, LocalDate fromDate);

    Optional<EventCountdown> findByFamilyAndEventKey(Family family, String eventKey);

    void deleteByFamilyAndEventKey(Family family, String eventKey);
}
