package com.familyhub.demo.service;

import com.familyhub.demo.config.InboxProperties;
import com.familyhub.demo.config.PushProperties;
import com.familyhub.demo.inbox.Reply;
import com.familyhub.demo.inbox.ReplySender;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.FamilyMember;
import com.familyhub.demo.model.MemberRole;
import com.familyhub.demo.model.PushSubscription;
import com.familyhub.demo.repository.FamilyMemberRepository;
import com.familyhub.demo.repository.PushSubscriptionRepository;
import tools.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Delivers high-priority FamilyHub notifications to phones and inboxes via BOTH
 * outbound PWA Web Push (VAPID) and Gmail SMTP email, respecting each member's
 * channel preferences. Failures are logged and never break the calling mutation.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AlertDispatchService {
    private final FamilyMemberRepository familyMemberRepository;
    private final PushSubscriptionRepository pushSubscriptionRepository;
    private final WebPushSender webPushSender;
    private final ReplySender replySender;
    private final PushProperties pushProperties;
    private final InboxProperties inboxProperties;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public record DispatchResult(int pushSent, int emailSent, boolean pushConfigured, boolean emailConfigured) {}

    /** Notifies every PARENT member in the family who opted into Push and/or Email. */
    @Transactional
    public DispatchResult notifyParents(Family family, String title, String body, String actionUrl, String tag) {
        List<FamilyMember> parents = familyMemberRepository.findByFamily(family)
                .stream()
                .filter(m -> m.getRole() == MemberRole.PARENT)
                .toList();
        return dispatchToMembers(family, parents, title, body, actionUrl, tag);
    }

    /** Notifies one specific member if they opted into Push and/or Email. */
    @Transactional
    public DispatchResult notifyMember(Family family, FamilyMember member, String title, String body,
                                       String actionUrl, String tag) {
        if (member == null) {
            return new DispatchResult(0, 0, pushProperties.isConfigured(), inboxProperties.configured());
        }
        return dispatchToMembers(family, List.of(member), title, body, actionUrl, tag);
    }

    /** Sends a test alert to one member (or all parents if memberId is null). */
    @Transactional
    public DispatchResult sendTest(Family family, UUID memberId) {
        String title = "FamilyHub Test Alert";
        String body = "Alerts are working! You will receive notifications here when approvals or reminders arrive.";
        if (memberId != null) {
            FamilyMember member = familyMemberRepository.findById(memberId)
                    .filter(m -> m.getFamily().getId().equals(family.getId()))
                    .orElse(null);
            if (member != null) {
                return notifyMember(family, member, title, body, "/?alerts=1", "familyhub-test");
            }
        }
        return notifyParents(family, title, body, "/?alerts=1", "familyhub-test");
    }

    private DispatchResult dispatchToMembers(Family family, List<FamilyMember> recipients, String title,
                                             String body, String actionUrl, String tag) {
        boolean pushConfigured = pushProperties.isConfigured();
        boolean emailConfigured = inboxProperties.configured();
        if (recipients.isEmpty()) {
            return new DispatchResult(0, 0, pushConfigured, emailConfigured);
        }

        int pushSent = 0;
        int emailSent = 0;

        // 1. Outbound Web Push
        List<UUID> pushMemberIds = recipients.stream()
                .filter(FamilyMember::isPushAlertsEnabled)
                .map(FamilyMember::getId)
                .toList();
        if (pushConfigured && !pushMemberIds.isEmpty()) {
            String payload = buildPushPayload(title, body, actionUrl, tag);
            List<PushSubscription> subs = pushSubscriptionRepository.findByFamilyAndMemberIdIn(family, pushMemberIds);
            Instant now = Instant.now(clock);
            for (PushSubscription sub : subs) {
                WebPushSender.Result result = webPushSender.send(sub, payload);
                if (result == WebPushSender.Result.SENT) {
                    sub.setLastUsedAt(now);
                    pushSubscriptionRepository.save(sub);
                    pushSent++;
                } else if (result == WebPushSender.Result.GONE) {
                    pushSubscriptionRepository.delete(sub);
                }
            }
        }

        // 2. Gmail SMTP Email
        if (emailConfigured) {
            for (FamilyMember member : recipients) {
                if (!member.isEmailAlertsEnabled()) {
                    continue;
                }
                String email = member.getEmail();
                if (email == null || email.isBlank()) {
                    continue;
                }
                try {
                    replySender.send(new Reply(
                            email.trim(),
                            List.of(),
                            "[FamilyHub] " + title,
                            null,
                            body + "\n\n— FamilyHub"
                    ));
                    emailSent++;
                } catch (Exception ex) {
                    log.warn("Alert email failed for member {}: {}", member.getId(), ex.getMessage());
                }
            }
        }

        return new DispatchResult(pushSent, emailSent, pushConfigured, emailConfigured);
    }

    private String buildPushPayload(String title, String body, String actionUrl, String tag) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("title", title);
        map.put("body", body);
        map.put("url", actionUrl == null || actionUrl.isBlank() ? "/" : actionUrl);
        if (tag != null && !tag.isBlank()) {
            map.put("tag", tag);
        }
        try {
            return objectMapper.writeValueAsString(map);
        } catch (Exception ex) {
            return "{\"title\":\"FamilyHub\",\"body\":\"New alert\",\"url\":\"/\"}";
        }
    }
}
