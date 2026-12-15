package com.familyhub.demo.service;

import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Short passes a parent gets for unlocking with their PIN or app code, so the steps
 * that follow (approving, changing settings) need not ask again.
 *
 * <p>An app code changes every 30 seconds and can be used once, so it cannot be sent
 * again with each later step the way a PIN was. The pass stands in for it. It lasts
 * five minutes from the unlock and using it does not extend it (user, 2026-12-01).
 *
 * <p>Passes live only in this process's memory: a restart ends them all, which just
 * asks the parent for their PIN again. Nothing about them is stored.
 */
@Service
public class ParentPassStore {
    /** Every pass starts with this, which is how a pass is told apart from a PIN or code. */
    public static final String PREFIX = "pp_";
    /** How long a pass lasts after the unlock that issued it. */
    public static final Duration LIFETIME = Duration.ofMinutes(5);

    private static final int TOKEN_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * One parent's pass.
     *
     * @param token     what the app sends in place of a PIN
     * @param memberId  the parent it stands for
     * @param expiresAt when it stops working
     * @param fromPhone true when a trusted phone got it without a PIN; see {@link #issueForPhone}
     */
    public record Pass(String token, UUID memberId, Instant expiresAt, boolean fromPhone) {
    }

    private record Entry(UUID familyId, Pass pass) {
    }

    private final Map<String, Entry> passes = new ConcurrentHashMap<>();
    private final Clock clock;

    /** @param clock when passes start and end */
    public ParentPassStore(Clock clock) {
        this.clock = clock;
    }

    /** Issues a new pass for a parent who has just proved who they are. */
    public Pass issue(UUID familyId, UUID memberId) {
        return issue(familyId, memberId, false);
    }

    /**
     * Issues a pass to a parent's trusted phone, with no PIN typed. It does what any pass
     * does, except the steps that still want a typed PIN (system changes, deleting photos).
     */
    public Pass issueForPhone(UUID familyId, UUID memberId) {
        return issue(familyId, memberId, true);
    }

    private Pass issue(UUID familyId, UUID memberId, boolean fromPhone) {
        Instant now = Instant.now(clock);
        passes.values().removeIf(entry -> !entry.pass().expiresAt().isAfter(now));
        byte[] random = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(random);
        String token = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        Pass pass = new Pass(token, memberId, now.plus(LIFETIME), fromPhone);
        passes.put(token, new Entry(familyId, pass));
        return pass;
    }

    /**
     * The pass behind a token, while it lasts and only within the family it was issued in.
     *
     * @return the pass, or empty for an unknown, ended or other family's token
     */
    public Optional<Pass> find(UUID familyId, String token) {
        if (token == null) {
            return Optional.empty();
        }
        Entry entry = passes.get(token);
        if (entry == null || !entry.familyId().equals(familyId)) {
            return Optional.empty();
        }
        if (!entry.pass().expiresAt().isAfter(Instant.now(clock))) {
            passes.remove(token);
            return Optional.empty();
        }
        return Optional.of(entry.pass());
    }

    /** Ends every pass a parent holds (their app was removed, or they became a kid). */
    public void revoke(UUID memberId) {
        passes.values().removeIf(entry -> entry.pass().memberId().equals(memberId));
    }

    /** Ends the passes a parent's trusted phones got, leaving those from a typed PIN. */
    public void revokeFromPhones(UUID memberId) {
        passes.values().removeIf(entry -> entry.pass().fromPhone() && entry.pass().memberId().equals(memberId));
    }

    /** How many passes are held; for tests. */
    int size() {
        return passes.size();
    }
}
