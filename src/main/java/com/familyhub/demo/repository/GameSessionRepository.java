package com.familyhub.demo.repository;

import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.model.GameSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Game sessions bought. */
public interface GameSessionRepository extends JpaRepository<GameSession, UUID> {

    /** Sessions still running: not quit and not past their end (a session with no limit has none). */
    @Query("select s from GameSession s where s.family = :family and s.endedAt is null "
            + "and (s.endsAt is null or s.endsAt > :now) "
            + "order by s.startedAt")
    List<GameSession> findActive(@Param("family") Family family, @Param("now") Instant now);

    /** Minutes a member bought since a moment (the start of their day); quitting early still counts. */
    @Query("select coalesce(sum(s.minutes), 0) from GameSession s where s.member = :member and s.startedAt >= :since")
    int sumMinutesSince(@Param("member") FamilyMember member, @Param("since") Instant since);

    Optional<GameSession> findByIdAndFamily(UUID id, Family family);
}
