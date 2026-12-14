package com.familyhub.demo.service;

import com.familyhub.demo.dto.LearnBackup;
import com.familyhub.demo.exception.BadRequestException;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.model.Flashcard;
import com.familyhub.demo.model.FlashcardDeck;
import com.familyhub.demo.model.FlashcardProgress;
import com.familyhub.demo.model.LearnMemberLimit;
import com.familyhub.demo.model.LearnSettings;
import com.familyhub.demo.model.LearnSite;
import com.familyhub.demo.repository.FlashcardDeckRepository;
import com.familyhub.demo.repository.FlashcardProgressRepository;
import com.familyhub.demo.repository.FlashcardRepository;
import com.familyhub.demo.repository.LearnMemberLimitRepository;
import com.familyhub.demo.repository.LearnSettingsRepository;
import com.familyhub.demo.repository.LearnSiteRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Learn's part of the family backup (see {@link LearnBackup}). The backup services call
 * it in three steps: {@link #validate} before anything changes, {@link #deleteAll} inside
 * the restore's wipe (which flushes before anything is written back), then {@link #restore}.
 */
@Service
@RequiredArgsConstructor
public class LearnBackupService {
    private final LearnSettingsRepository learnSettingsRepository;
    private final LearnMemberLimitRepository learnMemberLimitRepository;
    private final LearnSiteRepository learnSiteRepository;
    private final FlashcardDeckRepository flashcardDeckRepository;
    private final FlashcardRepository flashcardRepository;
    private final FlashcardProgressRepository flashcardProgressRepository;
    private final Clock clock;

    /**
     * Describes the family's Learn: settings, limits, sites, and decks with cards and progress.
     *
     * @param memberRefs each member's ref in the file being written
     * @return the Learn section; rows pointing at a member who is gone are left out
     */
    @Transactional(readOnly = true)
    public LearnBackup exportAll(Family family, Map<UUID, String> memberRefs) {
        LearnBackup.Settings settings = learnSettingsRepository.findById(family.getId())
                .map(s -> new LearnBackup.Settings(s.isEnabled(), s.isCostsPoints(), s.getPointsPerBlock(),
                        s.getBlockMinutes(), s.isDailyCapEnabled(), s.getDailyCapMinutes()))
                .orElse(null);

        List<LearnBackup.MemberLimit> limits = learnMemberLimitRepository
                .findByFamilyIdOrderByMemberId(family.getId()).stream()
                .filter(l -> memberRefs.containsKey(l.getMemberId()))
                .map(l -> new LearnBackup.MemberLimit(memberRefs.get(l.getMemberId()), l.getDailyMinutes()))
                .toList();

        List<LearnBackup.Site> sites = learnSiteRepository.findByFamilyOrderBySortOrderAscCreatedAtAsc(family).stream()
                .map(s -> new LearnBackup.Site(s.getTitle(), s.getUrl(), s.getCategory(), s.getIcon(), s.getKind(),
                        s.isEnabled(), refs(s.getMemberIds(), memberRefs)))
                .toList();

        List<LearnBackup.Deck> decks = flashcardDeckRepository.findByFamilyOrderByCreatedAtAsc(family).stream()
                .map(d -> deck(d, memberRefs))
                .toList();

        return new LearnBackup(settings, limits, sites, decks);
    }

    private LearnBackup.Deck deck(FlashcardDeck deck, Map<UUID, String> memberRefs) {
        Map<UUID, List<FlashcardProgress>> progressByCard = flashcardProgressRepository.findByDeckId(deck.getId())
                .stream()
                .filter(p -> memberRefs.containsKey(p.getMemberId()))
                .collect(Collectors.groupingBy(FlashcardProgress::getCardId));
        List<LearnBackup.Card> cards = flashcardRepository.findByDeckIdOrderBySortOrderAsc(deck.getId()).stream()
                .map(c -> new LearnBackup.Card(c.getFront(), c.getBack(),
                        progressByCard.getOrDefault(c.getId(), List.of()).stream()
                                .map(p -> new LearnBackup.Progress(memberRefs.get(p.getMemberId()), p.getStability(),
                                        p.getDifficulty(), p.getReps(), p.getLapses(), p.getDueAt(),
                                        p.getFirstReviewedAt(), p.getLastReviewedAt()))
                                // A stable order, so two exports of the same state are the same file.
                                .sorted(Comparator.comparing(LearnBackup.Progress::member))
                                .toList()))
                .toList();
        String owner = deck.getMemberId() == null ? null : memberRefs.get(deck.getMemberId());
        return new LearnBackup.Deck(deck.getTitle(), deck.getSubject(), owner, deck.getPointsPerSession(),
                deck.getStarterKey(), cards);
    }

    private static List<String> refs(Set<UUID> memberIds, Map<UUID, String> memberRefs) {
        return memberIds.stream().map(memberRefs::get).filter(Objects::nonNull).sorted().toList();
    }

    /**
     * Checks a Learn section before a restore changes anything.
     *
     * @param memberRefs the refs of the members in the same file
     * @throws BadRequestException naming the row that points at an unknown member, repeats
     *                             one, or holds a site address the app won't open
     */
    public void validate(LearnBackup learn, Set<String> memberRefs) {
        if (learn == null) {
            return;
        }
        Set<String> limited = new HashSet<>();
        for (LearnBackup.MemberLimit limit : orEmpty(learn.memberLimits())) {
            if (!memberRefs.contains(limit.member())) {
                throw new BadRequestException("A Learn limit refers to an unknown member.");
            }
            if (!limited.add(limit.member())) {
                throw new BadRequestException("The backup holds two Learn limits for one member.");
            }
        }
        for (LearnBackup.Site site : orEmpty(learn.sites())) {
            try {
                LearnSiteService.webAddress(site.url());
            } catch (BadRequestException e) {
                throw new BadRequestException(
                        "Learn site \"%s\" doesn't have a web address the app will open.".formatted(site.title()));
            }
            for (String member : orEmpty(site.members())) {
                if (!memberRefs.contains(member)) {
                    throw new BadRequestException(
                            "Learn site \"%s\" refers to an unknown member.".formatted(site.title()));
                }
            }
        }
        for (LearnBackup.Deck deck : orEmpty(learn.decks())) {
            if (deck.member() != null && !memberRefs.contains(deck.member())) {
                throw new BadRequestException(
                        "Flashcard deck \"%s\" refers to an unknown member.".formatted(deck.title()));
            }
            for (LearnBackup.Card card : deck.cards()) {
                Set<String> seen = new HashSet<>();
                for (LearnBackup.Progress progress : orEmpty(card.progress())) {
                    if (!memberRefs.contains(progress.member())) {
                        throw new BadRequestException(
                                "Flashcard deck \"%s\" holds progress for an unknown member.".formatted(deck.title()));
                    }
                    if (!seen.add(progress.member())) {
                        throw new BadRequestException(
                                "Flashcard deck \"%s\" holds a card's progress twice for one member."
                                        .formatted(deck.title()));
                    }
                }
            }
        }
    }

    /**
     * Removes the family's Learn settings, limits, sites and decks. The database removes
     * each deck's cards, progress, answers and awards with it; Learn's time log stays.
     * The caller flushes before writing anything back.
     */
    @Transactional
    public void deleteAll(Family family) {
        flashcardDeckRepository.deleteAll(flashcardDeckRepository.findByFamilyOrderByCreatedAtAsc(family));
        learnSiteRepository.deleteAll(learnSiteRepository.findByFamilyOrderBySortOrderAscCreatedAtAsc(family));
        learnMemberLimitRepository.deleteByFamilyId(family.getId());
        learnSettingsRepository.findById(family.getId()).ifPresent(learnSettingsRepository::delete);
    }

    /** What a restore wrote back, for the confirmation the family sees. */
    public record RestoreCounts(int sites, int decks, int cards) {
        static final RestoreCounts NONE = new RestoreCounts(0, 0, 0);
    }

    /**
     * Writes a validated Learn section back. A file without one (from before Learn was
     * backed up) leaves Learn empty, as with every other section.
     *
     * @param members the restored members by their ref in the file
     * @return how many sites, decks and cards were written
     */
    @Transactional
    public RestoreCounts restore(LearnBackup learn, Family family, Map<String, FamilyMember> members) {
        if (learn == null) {
            return RestoreCounts.NONE;
        }
        if (learn.settings() != null) {
            LearnBackup.Settings s = learn.settings();
            LearnSettings settings = new LearnSettings();
            settings.setFamilyId(family.getId());
            settings.setEnabled(s.enabled());
            settings.setCostsPoints(s.costsPoints());
            settings.setPointsPerBlock(s.pointsPerBlock());
            settings.setBlockMinutes(s.blockMinutes());
            settings.setDailyCapEnabled(s.dailyCapEnabled());
            settings.setDailyCapMinutes(s.dailyCapMinutes());
            learnSettingsRepository.save(settings);
        }
        for (LearnBackup.MemberLimit l : orEmpty(learn.memberLimits())) {
            LearnMemberLimit limit = new LearnMemberLimit();
            limit.setMemberId(members.get(l.member()).getId());
            limit.setFamilyId(family.getId());
            limit.setDailyMinutes(l.dailyMinutes());
            learnMemberLimitRepository.save(limit);
        }
        Instant now = clock.instant();
        List<LearnBackup.Site> sites = orEmpty(learn.sites());
        for (int i = 0; i < sites.size(); i++) {
            LearnBackup.Site s = sites.get(i);
            LearnSite site = new LearnSite();
            site.setFamily(family);
            site.setTitle(s.title().trim());
            site.setUrl(LearnSiteService.webAddress(s.url()));
            site.setCategory(s.category());
            site.setIcon(s.icon());
            site.setKind(s.kind());
            site.setSortOrder(i);
            site.setEnabled(s.enabled());
            site.setCreatedAt(now);
            site.setMemberIds(orEmpty(s.members()).stream().map(ref -> members.get(ref).getId())
                    .collect(Collectors.toCollection(LinkedHashSet::new)));
            learnSiteRepository.save(site);
        }
        List<LearnBackup.Deck> decks = orEmpty(learn.decks());
        int cards = 0;
        for (int i = 0; i < decks.size(); i++) {
            // Decks list oldest first; a millisecond apart keeps the file's order.
            restoreDeck(decks.get(i), family, members, now.plusMillis(i));
            cards += decks.get(i).cards().size();
        }
        return new RestoreCounts(sites.size(), decks.size(), cards);
    }

    private void restoreDeck(LearnBackup.Deck d, Family family, Map<String, FamilyMember> members, Instant createdAt) {
        FlashcardDeck deck = new FlashcardDeck();
        deck.setFamily(family);
        deck.setTitle(d.title().trim());
        deck.setSubject(d.subject());
        deck.setMemberId(d.member() == null ? null : members.get(d.member()).getId());
        deck.setPointsPerSession(d.pointsPerSession());
        deck.setStarterKey(d.starterKey());
        deck.setCreatedAt(createdAt);
        deck = flashcardDeckRepository.save(deck);

        List<FlashcardProgress> progress = new ArrayList<>();
        for (int i = 0; i < d.cards().size(); i++) {
            LearnBackup.Card c = d.cards().get(i);
            Flashcard card = new Flashcard();
            card.setDeckId(deck.getId());
            card.setFront(c.front().trim());
            card.setBack(c.back().trim());
            card.setSortOrder(i);
            card.setCreatedAt(createdAt);
            card = flashcardRepository.save(card);
            for (LearnBackup.Progress p : orEmpty(c.progress())) {
                FlashcardProgress row = new FlashcardProgress();
                row.setCardId(card.getId());
                row.setDeckId(deck.getId());
                row.setMemberId(members.get(p.member()).getId());
                row.setStability(p.stability());
                row.setDifficulty(p.difficulty());
                row.setReps(p.reps());
                row.setLapses(p.lapses());
                row.setDueAt(p.dueAt());
                row.setFirstReviewedAt(p.firstReviewedAt());
                row.setLastReviewedAt(p.lastReviewedAt());
                progress.add(row);
            }
        }
        flashcardProgressRepository.saveAll(progress);
    }

    private static <T> List<T> orEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }
}
