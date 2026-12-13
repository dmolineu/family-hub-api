package com.familyhub.demo.repository;

import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.LearnSite;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The family's Learn list. */
public interface LearnSiteRepository extends JpaRepository<LearnSite, UUID> {

    List<LearnSite> findByFamilyOrderBySortOrderAscCreatedAtAsc(Family family);

    Optional<LearnSite> findByIdAndFamily(UUID id, Family family);

    /** The place after the last site, for a new one. */
    @Query("select coalesce(max(s.sortOrder), -1) + 1 from LearnSite s where s.family = :family")
    int nextSortOrder(@Param("family") Family family);
}
