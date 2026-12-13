package com.familyhub.demo.service;

import com.familyhub.demo.dto.WallMessageRequest;
import com.familyhub.demo.dto.WallMessageResponse;
import com.familyhub.demo.exception.ResourceNotFoundException;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.model.WallMessage;
import com.familyhub.demo.repository.FamilyMemberRepository;
import com.familyhub.demo.repository.WallMessageRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Messages for the wall. Any signed-in device of the family may send or dismiss one:
 * they are notes like a fridge whiteboard, not decisions, so no PIN is asked.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WallMessageService {
    /** How long a message stays up when nobody dismisses it. */
    static final Duration SHOWN_FOR = Duration.ofHours(24);

    private final WallMessageRepository wallMessageRepository;
    private final FamilyMemberRepository familyMemberRepository;
    private final Clock clock;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private FamilyEventBus eventBus;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private AlertDispatchService alertDispatchService;

    /**
     * Sends a message to the family's wall.
     *
     * @throws ResourceNotFoundException when the sender is not a member of this family (404)
     */
    @Transactional
    public WallMessageResponse send(Family family, WallMessageRequest request) {
        String cleanText = request.text() == null ? "" : request.text().trim();
        String drawing = request.drawingDataUrl() == null ? null : request.drawingDataUrl().trim();
        if (drawing != null && drawing.isEmpty()) {
            drawing = null;
        }
        if (drawing != null) {
            if (!drawing.startsWith("data:image/png;base64,") || drawing.length() > 350_000) {
                throw new com.familyhub.demo.exception.BadRequestException("Drawing must be a PNG under 250 KB.");
            }
        }
        if (cleanText.isEmpty() && drawing == null) {
            throw new com.familyhub.demo.exception.BadRequestException("Type a message");
        }
        FamilyMember from = request.fromMemberId() == null ? null
                : familyMemberRepository.findById(request.fromMemberId())
                        .filter(m -> m.getFamily().getId().equals(family.getId()))
                        .orElseThrow(() -> new ResourceNotFoundException("Family Member", request.fromMemberId()));
        WallMessage message = new WallMessage();
        message.setFamily(family);
        message.setText(cleanText.isEmpty() ? "Drawing" : cleanText);
        message.setDrawingDataUrl(drawing);
        message.setFromMember(from);
        message.setFromName(from == null ? null : from.getName());
        message.setCreatedAt(Instant.now(clock));
        WallMessage saved = wallMessageRepository.save(message);
        log.info("Wall message sent, messageId={}, familyId={}", saved.getId(), family.getId());
        if (eventBus != null) {
            eventBus.publish(family.getId(), "messages");
            eventBus.publish(family.getId(), "alerts");
        }
        if (alertDispatchService != null) {
            String sender = from == null ? "Family Wall" : from.getName();
            alertDispatchService.notifyParents(
                    family,
                    "Note from " + sender,
                    saved.getText(),
                    "/",
                    "familyhub-wall-note"
            );
        }
        return WallMessageResponse.toDto(saved);
    }

    /** Messages still up: not dismissed and under a day old, newest first. */
    public List<WallMessageResponse> active(Family family) {
        return wallMessageRepository
                .findTop20ByFamilyAndDismissedAtIsNullAndCreatedAtAfterOrderByCreatedAtDesc(
                        family, Instant.now(clock).minus(SHOWN_FOR))
                .stream()
                .map(WallMessageResponse::toDto)
                .toList();
    }

    /**
     * Takes a message off the wall on every screen.
     *
     * @throws ResourceNotFoundException for a message of another family (404)
     */
    @Transactional
    public void dismiss(Family family, UUID id) {
        WallMessage message = wallMessageRepository.findByIdAndFamily(id, family)
                .orElseThrow(() -> new ResourceNotFoundException("Wall message", id));
        if (message.getDismissedAt() == null) {
            message.setDismissedAt(Instant.now(clock));
            wallMessageRepository.save(message);
        }
    }
}
