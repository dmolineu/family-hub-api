package com.familyhub.demo.repository;

import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.model.FamilyPoll;
import com.familyhub.demo.model.FamilyPollVote;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FamilyPollVoteRepository extends JpaRepository<FamilyPollVote, UUID> {
    List<FamilyPollVote> findByPoll(FamilyPoll poll);

    Optional<FamilyPollVote> findByPollAndMember(FamilyPoll poll, FamilyMember member);
}
