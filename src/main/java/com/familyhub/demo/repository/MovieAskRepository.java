package com.familyhub.demo.repository;

import com.familyhub.demo.model.MovieAsk;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Movie Night asks, always read within one family. */
public interface MovieAskRepository extends JpaRepository<MovieAsk, UUID> {
    /** One ask of this family's. */
    Optional<MovieAsk> findByIdAndFamilyId(UUID id, UUID familyId);

    /** This family's asks made since the given time, newest first. */
    List<MovieAsk> findByFamilyIdAndCreatedAtAfterOrderByCreatedAtDesc(UUID familyId, Instant since);

    /** This family's asks in one state, newest first. */
    List<MovieAsk> findByFamilyIdAndStatusOrderByCreatedAtDesc(UUID familyId, String status);

    /** A waiting ask for the same movie, so asking twice does not add a second. */
    Optional<MovieAsk> findFirstByFamilyIdAndTmdbIdAndStatus(UUID familyId, int tmdbId, String status);

    /** How many asks of this family's are in one state. */
    long countByFamilyIdAndStatus(UUID familyId, String status);
}
