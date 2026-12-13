package com.familyhub.demo.repository;

import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FamilyPoll;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FamilyPollRepository extends JpaRepository<FamilyPoll, UUID> {
    List<FamilyPoll> findByFamilyAndClosedAtIsNullOrderByCreatedAtDesc(Family family);

    Optional<FamilyPoll> findByIdAndFamily(UUID id, Family family);
}
