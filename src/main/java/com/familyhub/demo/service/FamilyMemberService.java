package com.familyhub.demo.service;

import com.familyhub.demo.repository.ThemePackRepository;


import com.familyhub.demo.dto.FamilyMemberRequest;
import com.familyhub.demo.dto.FamilyMemberResponse;
import com.familyhub.demo.exception.BadRequestException;
import com.familyhub.demo.exception.ResourceNotFoundException;
import com.familyhub.demo.mapper.FamilyMemberMapper;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.repository.ChoreTemplateRepository;
import com.familyhub.demo.repository.FamilyMemberRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class FamilyMemberService {
    private final FamilyMemberRepository familyMemberRepository;
    private final ChoreTemplateRepository choreTemplateRepository;
    private final ThemePackRepository themePackRepository;

    public List<FamilyMemberResponse> findAllMembers(Family family) {
         return familyMemberRepository.findByFamily(family)
                 .stream()
                 .map(FamilyMemberMapper::toDto)
                 .toList();
    }

    public FamilyMemberResponse findById(Family family, UUID familyMemberId) {
        FamilyMember familyMember = findById(familyMemberId);
        if (!isMemberOfFamily(family, familyMember)) {
            throw new AccessDeniedException("Unauthorized");
        }
        return FamilyMemberMapper.toDto(familyMember);
    }

    @Transactional
    public FamilyMemberResponse addFamilyMember(Family family, FamilyMemberRequest toAdd) {
        FamilyMember member = FamilyMemberMapper.toEntity(toAdd, family);
        member.setSortOrder(familyMemberRepository.nextSortOrder(family));
        FamilyMember saved = familyMemberRepository.save(member);
        log.info("Family member created, memberId={}, familyId={}", saved.getId(), family.getId());
        return FamilyMemberMapper.toDto(saved);
    }

    @Transactional
    public FamilyMemberResponse updateFamilyMember(
            Family family,
            UUID familyMemberId,
            FamilyMemberRequest update) {

        // Check if familyMember with passed uuid exists
        FamilyMember toBeUpdated = findById(familyMemberId);

        // Check if the uuid passed as args belongs to authenticated family
        if (!isMemberOfFamily(family, toBeUpdated)) {
            throw new AccessDeniedException("Unauthorized");
        }

        // Apply updates
        toBeUpdated.setName(update.name());
        toBeUpdated.setColor(update.color());
        toBeUpdated.setAvatarUrl(MemberAvatars.normalize(update.avatarUrl()).orElse(null));
        toBeUpdated.setEmail(update.email());
        if (update.birthday() != null) {
            update.birthday().validate(LocalDate.now());
        }
        toBeUpdated.setBirthday(update.birthday());

        // Save
        FamilyMember saved = familyMemberRepository.save(toBeUpdated);
        log.info("Family member updated, memberId={}, familyId={}", saved.getId(), family.getId());
        return FamilyMemberMapper.toDto(saved);
    }

    @Transactional
    public void deleteFamilyMember(Family family, UUID familyMemberId) {
        // Check if familyMember with passed uuid exists
        FamilyMember toBeDeleted = findById(familyMemberId);

        // Check if the uuid passed as args belongs to authenticated family
        if (!isMemberOfFamily(family, toBeDeleted)) {
            throw new AccessDeniedException("Unauthorized");
        }

        if (choreTemplateRepository.existsByAssignedToMemberAndArchivedAtIsNull(toBeDeleted)) {
            throw new BadRequestException("Reassign or archive this member's recurring chores before deleting them.");
        }

        familyMemberRepository.delete(toBeDeleted);
        log.info("Family member deleted, memberId={}, familyId={}", familyMemberId, family.getId());
    }

    /**
     * Sets the look a screen switches to when this member is tapped: a built-in look,
     * one of the family's theme packs by name, or null for the screen's own look.
     *
     * @throws BadRequestException when the theme is malformed or names no pack the family has
     */
    @Transactional
    public FamilyMemberResponse setTheme(Family family, UUID familyMemberId, String theme) {
        FamilyMember member = findById(familyMemberId);
        if (!isMemberOfFamily(family, member)) {
            throw new AccessDeniedException("Unauthorized");
        }
        String trimmed = checkedTheme(family, theme);
        member.setTheme(trimmed);
        log.info("Member theme set, memberId={}, familyId={}, theme={}", familyMemberId, family.getId(), trimmed);
        return FamilyMemberMapper.toDto(familyMemberRepository.save(member));
    }

    /**
     * Sets the look a member's screen switches to after sunset, in the same forms as
     * their day look; null or blank keeps the day look on at night. The day look is
     * left as it is.
     *
     * @throws AccessDeniedException for a member of another family
     * @throws BadRequestException   when the theme is malformed or names no pack the family has
     */
    @Transactional
    public FamilyMemberResponse setNightTheme(Family family, UUID familyMemberId, String theme) {
        FamilyMember member = findById(familyMemberId);
        if (!isMemberOfFamily(family, member)) {
            throw new AccessDeniedException("Unauthorized");
        }
        String trimmed = checkedTheme(family, theme);
        member.setNightTheme(trimmed);
        log.info("Member night theme set, memberId={}, familyId={}, theme={}", familyMemberId, family.getId(), trimmed);
        return FamilyMemberMapper.toDto(familyMemberRepository.save(member));
    }

    /**
     * Puts a hat on a member's picture, or (null or blank) takes it off.
     *
     * @throws AccessDeniedException for a member of another family
     * @throws BadRequestException   for a hat the app doesn't draw
     */
    @Transactional
    public FamilyMemberResponse setHat(Family family, UUID familyMemberId, String hat) {
        FamilyMember member = findById(familyMemberId);
        if (!isMemberOfFamily(family, member)) {
            throw new AccessDeniedException("Unauthorized");
        }
        String trimmed = hat == null || hat.isBlank() ? null : hat.trim();
        if (!MemberHats.isKnown(trimmed)) {
            throw new BadRequestException("No hat called \"" + trimmed + "\"");
        }
        member.setHat(trimmed);
        return FamilyMemberMapper.toDto(familyMemberRepository.save(member));
    }

    /** Updates this member's alert delivery channels (email, push, and ntfy). */
    @Transactional
    public FamilyMemberResponse updateNotifications(Family family, UUID familyMemberId,
                                                    String email, Boolean emailAlertsEnabled,
                                                    Boolean pushAlertsEnabled,
                                                    String ntfyTopicUrl, Boolean ntfyAlertsEnabled) {
        FamilyMember member = findById(familyMemberId);
        if (!isMemberOfFamily(family, member)) {
            throw new AccessDeniedException("Unauthorized");
        }
        if (email != null) {
            String trimmed = email.trim();
            member.setEmail(trimmed.isEmpty() ? null : trimmed);
        }
        if (emailAlertsEnabled != null) {
            member.setEmailAlertsEnabled(emailAlertsEnabled);
        }
        if (pushAlertsEnabled != null) {
            member.setPushAlertsEnabled(pushAlertsEnabled);
        }
        if (ntfyTopicUrl != null) {
            String trimmed = ntfyTopicUrl.trim();
            if (!trimmed.isEmpty() && !trimmed.startsWith("https://")) {
                throw new BadRequestException("An ntfy topic URL must start with https://");
            }
            member.setNtfyTopicUrl(trimmed.isEmpty() ? null : trimmed);
        }
        if (ntfyAlertsEnabled != null) {
            member.setNtfyAlertsEnabled(ntfyAlertsEnabled);
        }
        return FamilyMemberMapper.toDto(familyMemberRepository.save(member));
    }

    /** A theme trimmed to null when blank, checked to be a look or one of the family's packs. */
    private String checkedTheme(Family family, String theme) {
        String trimmed = theme == null || theme.isBlank() ? null : theme.trim();
        if (trimmed != null) {
            if (!MemberThemes.isWellFormed(trimmed)) {
                throw new BadRequestException("A theme is builtin:<look> or pack:<pack name>");
            }
            MemberThemes.packName(trimmed).ifPresent(name -> {
                if (!themePackRepository.existsByFamilyIdAndNameIgnoreCase(family.getId(), name)) {
                    throw new BadRequestException("No theme pack named \"" + name + "\" in this family");
                }
            });
        }
        return trimmed;
    }

    // -- Helper methods --

    private FamilyMember findById(UUID familyMemberId) {
        return familyMemberRepository.findById(familyMemberId)
                .orElseThrow(() -> new ResourceNotFoundException("Family Member", familyMemberId));
    }

    private boolean isMemberOfFamily(Family family, FamilyMember familyMember) {
        return familyMember.getFamily().getId()
                .equals(family.getId());
    }
}
