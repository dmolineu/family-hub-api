package com.familyhub.demo.repository;

import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.model.GameBestScore;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Each member's best score per game. */
public interface GameBestScoreRepository extends JpaRepository<GameBestScore, UUID> {

    /** A member's best in one game, if they ever scored in it. */
    Optional<GameBestScore> findByMemberAndGame(FamilyMember member, String game);

    /** The family's board: by game, best first; the earlier of two equal scores first. */
    List<GameBestScore> findByFamilyOrderByGameAscScoreDescAchievedAtAsc(Family family);

    /** The highest score anyone else in the family holds in a game, or null when nobody does. */
    @Query("select max(s.score) from GameBestScore s where s.family = :family and s.game = :game "
            + "and s.member <> :member")
    Integer findBestOfOthers(@Param("family") Family family, @Param("game") String game,
                             @Param("member") FamilyMember member);

    void deleteByFamily(Family family);
}
