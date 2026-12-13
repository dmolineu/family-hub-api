package com.familyhub.demo.repository;

import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.model.PushSubscription;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PushSubscriptionRepository extends JpaRepository<PushSubscription, UUID> {
    List<PushSubscription> findByFamily(Family family);

    List<PushSubscription> findByFamilyAndMember(Family family, FamilyMember member);

    List<PushSubscription> findByFamilyAndMemberIdIn(Family family, List<UUID> memberIds);

    Optional<PushSubscription> findByEndpoint(String endpoint);

    void deleteByFamilyAndEndpoint(Family family, String endpoint);
}
