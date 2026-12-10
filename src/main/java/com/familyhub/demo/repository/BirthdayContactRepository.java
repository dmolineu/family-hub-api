package com.familyhub.demo.repository;

import com.familyhub.demo.model.BirthdayContact;
import com.familyhub.demo.model.Family;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Birthday contacts, by family. */
public interface BirthdayContactRepository extends JpaRepository<BirthdayContact, UUID> {

    /** All of a family's contacts. */
    List<BirthdayContact> findByFamily(Family family);

    /** One contact, only if it is this family's. */
    Optional<BirthdayContact> findByIdAndFamily(UUID id, Family family);

    /** Removes every contact of a family (a restore replaces them). */
    void deleteByFamily(Family family);
}
