package com.familyhub.demo.repository;

import com.familyhub.demo.model.ExtNotice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Extension API notices. */
public interface ExtNoticeRepository extends JpaRepository<ExtNotice, UUID> {
    /** Notices still up, newest first. */
    List<ExtNotice> findByFamilyIdAndExpiresAtAfterOrderByCreatedAtDesc(UUID familyId, Instant now);

    /** The notice a source raised under this key, live or expired. */
    Optional<ExtNotice> findByFamilyIdAndSourceAndNoticeKey(UUID familyId, String source, String noticeKey);
}
