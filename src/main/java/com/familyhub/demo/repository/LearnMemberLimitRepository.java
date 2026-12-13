package com.familyhub.demo.repository;

import com.familyhub.demo.model.LearnMemberLimit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/** Kids' own daily Learn limits. */
public interface LearnMemberLimitRepository extends JpaRepository<LearnMemberLimit, UUID> {

    List<LearnMemberLimit> findByFamilyIdOrderByMemberId(UUID familyId);

    void deleteByFamilyId(UUID familyId);
}
