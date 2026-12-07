package com.familyhub.demo.repository;

import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.PointRequest;
import com.familyhub.demo.model.PointRequestStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Members' ad-hoc point requests, always read through the owning family. */
public interface PointRequestRepository extends JpaRepository<PointRequest, UUID> {

    /** Requests in one state, oldest first. */
    List<PointRequest> findByFamilyAndStatusOrderByRequestedAtAsc(Family family, PointRequestStatus status);

    Optional<PointRequest> findByIdAndFamily(UUID id, Family family);

    long countByFamilyAndStatus(Family family, PointRequestStatus status);

    /** Removes a family's point requests (used on backup restore). */
    @Modifying(flushAutomatically = true)
    @Query("delete from PointRequest p where p.family = :family")
    void deleteByFamily(@Param("family") Family family);
}
