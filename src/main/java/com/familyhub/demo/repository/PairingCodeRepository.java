package com.familyhub.demo.repository;

import com.familyhub.demo.model.PairingCode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface PairingCodeRepository extends JpaRepository<PairingCode, UUID> {
    Optional<PairingCode> findByCode(String code);

    Optional<PairingCode> findByIdAndCode(UUID id, String code);
}
