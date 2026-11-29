package com.familyhub.demo.repository;

import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.WallMessage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Wall messages, by family. */
public interface WallMessageRepository extends JpaRepository<WallMessage, UUID> {

    /** Messages not dismissed and sent after a moment, newest first, at most 20. */
    List<WallMessage> findTop20ByFamilyAndDismissedAtIsNullAndCreatedAtAfterOrderByCreatedAtDesc(
            Family family, Instant after);

    Optional<WallMessage> findByIdAndFamily(UUID id, Family family);
}
