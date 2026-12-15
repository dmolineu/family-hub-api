package com.familyhub.demo.repository;

import com.familyhub.demo.model.TrustedPhone;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Parents' trusted phones, always read within one family. */
public interface TrustedPhoneRepository extends JpaRepository<TrustedPhone, UUID> {
    /** This family's phones, newest first. */
    List<TrustedPhone> findByFamilyIdOrderByCreatedAtDesc(UUID familyId);

    /** One phone of this family's. */
    Optional<TrustedPhone> findByIdAndFamilyId(UUID id, UUID familyId);

    /** The phone holding the secret with this hash, if it belongs to this family. */
    Optional<TrustedPhone> findByTokenHashAndFamilyId(String tokenHash, UUID familyId);

    /** Forgets every phone a parent trusted. */
    void deleteByMemberId(UUID memberId);
}
