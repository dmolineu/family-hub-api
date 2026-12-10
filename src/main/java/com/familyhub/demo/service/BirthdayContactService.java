package com.familyhub.demo.service;

import com.familyhub.demo.dto.BackupDocument.BirthdayContactBackup;
import com.familyhub.demo.dto.BirthdayContactRequest;
import com.familyhub.demo.dto.BirthdayContactResponse;
import com.familyhub.demo.dto.MemberBirthday;
import com.familyhub.demo.exception.ResourceNotFoundException;
import com.familyhub.demo.model.BirthdayContact;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.repository.BirthdayContactRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Relatives and friends kept for their birthdays. Any signed-in device of the family may
 * add, change or remove one (user, 2026-12-10): like a birthday list on the fridge, not a
 * decision, so no parent PIN is asked.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BirthdayContactService {
    private static final Comparator<BirthdayContact> BY_NAME =
            Comparator.comparing(BirthdayContact::getName, String.CASE_INSENSITIVE_ORDER);

    private final BirthdayContactRepository birthdayContactRepository;
    private final Clock clock;

    /** The family's contacts, A to Z by name. */
    public List<BirthdayContactResponse> list(Family family) {
        return birthdayContactRepository.findByFamily(family).stream()
                .sorted(BY_NAME)
                .map(BirthdayContactResponse::toDto)
                .toList();
    }

    /**
     * Adds a contact.
     *
     * @throws com.familyhub.demo.exception.BadRequestException for an impossible birthday or photo (400)
     */
    @Transactional
    public BirthdayContactResponse add(Family family, BirthdayContactRequest request) {
        BirthdayContact contact = new BirthdayContact();
        contact.setFamily(family);
        contact.setCreatedAt(Instant.now(clock));
        apply(contact, request.name(), request.birthday(), request.avatarUrl());
        BirthdayContact saved = birthdayContactRepository.save(contact);
        log.info("Birthday contact added, contactId={}, familyId={}", saved.getId(), family.getId());
        return BirthdayContactResponse.toDto(saved);
    }

    /**
     * Changes a contact's name, birthday or photo.
     *
     * @throws ResourceNotFoundException for a contact of another family (404)
     */
    @Transactional
    public BirthdayContactResponse update(Family family, UUID id, BirthdayContactRequest request) {
        BirthdayContact contact = find(family, id);
        apply(contact, request.name(), request.birthday(), request.avatarUrl());
        return BirthdayContactResponse.toDto(birthdayContactRepository.save(contact));
    }

    /**
     * Removes a contact.
     *
     * @throws ResourceNotFoundException for a contact of another family (404)
     */
    @Transactional
    public void remove(Family family, UUID id) {
        birthdayContactRepository.delete(find(family, id));
        log.info("Birthday contact removed, contactId={}, familyId={}", id, family.getId());
    }

    /** The contacts for a backup file. */
    public List<BirthdayContactBackup> exportAll(Family family) {
        return birthdayContactRepository.findByFamily(family).stream()
                .sorted(BY_NAME)
                .map(c -> new BirthdayContactBackup(c.getName(), c.getBirthday(), c.getAvatarUrl()))
                .toList();
    }

    /**
     * Replaces the family's contacts with a backup's; a file from before contacts existed
     * (null) leaves none. Each is checked as if it were added now.
     *
     * @return how many were restored
     */
    @Transactional
    public int replaceAll(List<BirthdayContactBackup> backups, Family family) {
        birthdayContactRepository.deleteByFamily(family);
        if (backups == null) {
            return 0;
        }
        for (BirthdayContactBackup backup : backups) {
            BirthdayContact contact = new BirthdayContact();
            contact.setFamily(family);
            contact.setCreatedAt(Instant.now(clock));
            apply(contact, backup.name(), backup.birthday(), backup.avatarUrl());
            birthdayContactRepository.save(contact);
        }
        return backups.size();
    }

    private BirthdayContact find(Family family, UUID id) {
        return birthdayContactRepository.findByIdAndFamily(id, family)
                .orElseThrow(() -> new ResourceNotFoundException("Birthday contact", id));
    }

    private void apply(BirthdayContact contact, String name, MemberBirthday birthday, String avatarUrl) {
        birthday.validate(LocalDate.now(clock));
        contact.setName(name.trim());
        contact.setBirthday(birthday);
        contact.setAvatarUrl(MemberAvatars.normalize(avatarUrl).orElse(null));
    }
}
