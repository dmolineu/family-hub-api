package com.familyhub.demo.repository;

import com.familyhub.demo.model.DeviceToken;
import com.familyhub.demo.model.Family;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DeviceTokenRepository extends JpaRepository<DeviceToken, UUID> {
    List<DeviceToken> findByFamilyAndRevokedAtIsNullOrderByCreatedAtDesc(Family family);

    Optional<DeviceToken> findByTokenHashAndRevokedAtIsNull(String tokenHash);

    Optional<DeviceToken> findByIdAndFamily(UUID id, Family family);
}
