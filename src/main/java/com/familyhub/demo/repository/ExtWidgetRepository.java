package com.familyhub.demo.repository;

import com.familyhub.demo.model.ExtWidget;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Extension API status tiles. */
public interface ExtWidgetRepository extends JpaRepository<ExtWidget, UUID> {
    /** Tiles still showing, grouped by source in the order each script sent them. */
    List<ExtWidget> findByFamilyIdAndExpiresAtAfterOrderBySourceAscSortOrderAsc(UUID familyId, Instant now);

    /** Clears one source's tiles before it sends its new set. */
    @Modifying
    @Query("delete from ExtWidget w where w.familyId = :familyId and w.source = :source")
    void deleteSource(UUID familyId, String source);
}
