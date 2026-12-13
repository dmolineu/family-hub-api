package com.familyhub.demo.repository;

import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.model.LearnSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Learn sessions, kept apart from game sessions so each has its own daily limit. */
public interface LearnSessionRepository extends JpaRepository<LearnSession, UUID> {

    /** Sessions still running: not stopped and not past their end. */
    @Query("select s from LearnSession s where s.family = :family and s.endedAt is null "
            + "and s.endsAt > :now order by s.startedAt")
    List<LearnSession> findActive(@Param("family") Family family, @Param("now") Instant now);

    /** Minutes a member started since a moment (the start of their day); stopping early still counts. */
    @Query("select coalesce(sum(s.minutes), 0) from LearnSession s where s.member = :member and s.startedAt >= :since")
    int sumMinutesSince(@Param("member") FamilyMember member, @Param("since") Instant since);

    Optional<LearnSession> findByIdAndFamily(UUID id, Family family);
}
