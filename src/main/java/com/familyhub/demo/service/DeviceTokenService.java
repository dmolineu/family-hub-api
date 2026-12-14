package com.familyhub.demo.service;

import com.familyhub.demo.dto.FamilyResponse;
import com.familyhub.demo.exception.BadRequestException;
import com.familyhub.demo.exception.ResourceNotFoundException;
import com.familyhub.demo.mapper.FamilyMapper;
import com.familyhub.demo.model.DeviceToken;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.PairingCode;
import com.familyhub.demo.repository.DeviceTokenRepository;
import com.familyhub.demo.repository.PairingCodeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Track K: revocable per-device opaque bearer tokens (`fh_dev_...`) and 6-digit TV-style
 * wall pairing codes so a kitchen display never needs the family password typed on it.
 */
@Service
@RequiredArgsConstructor
public class DeviceTokenService {
    public static final String TOKEN_PREFIX = "fh_dev_";
    private static final Set<String> ALLOWED_TYPES = Set.of("KIOSK", "PHONE", "AUTOMATION");
    private static final Duration PAIRING_TTL = Duration.ofMinutes(10);
    private static final Duration LAST_USED_TOUCH_INTERVAL = Duration.ofMinutes(5);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final DeviceTokenRepository deviceTokenRepository;
    private final PairingCodeRepository pairingCodeRepository;
    private final Clock clock;

    public record DeviceSummary(UUID id, String name, String deviceType, Instant createdAt, Instant lastUsedAt) {
        public static DeviceSummary from(DeviceToken d) {
            return new DeviceSummary(d.getId(), d.getName(), d.getDeviceType(), d.getCreatedAt(), d.getLastUsedAt());
        }
    }

    public record IssuedDevice(DeviceSummary device, String token) {}

    public record PairingStartResponse(UUID pairingId, String code, Instant expiresAt) {}

    public record PairingPollResponse(String status, String token, FamilyResponse family) {}

    @Transactional(readOnly = true)
    public List<DeviceSummary> listActive(Family family) {
        return deviceTokenRepository.findByFamilyAndRevokedAtIsNullOrderByCreatedAtDesc(family)
                .stream()
                .map(DeviceSummary::from)
                .toList();
    }

    @Transactional
    public IssuedDevice issue(Family family, String name, String deviceType) {
        String cleanName = name == null ? "" : name.trim();
        if (cleanName.isEmpty()) {
            throw new BadRequestException("Device name is required.");
        }
        String normalizedType = normalizeType(deviceType);
        String rawToken = generateRawToken();
        DeviceToken entity = new DeviceToken();
        entity.setFamily(family);
        entity.setName(cleanName);
        entity.setDeviceType(normalizedType);
        entity.setTokenHash(sha256Hex(rawToken));
        entity.setCreatedAt(Instant.now(clock));
        DeviceToken saved = deviceTokenRepository.save(entity);
        return new IssuedDevice(DeviceSummary.from(saved), rawToken);
    }

    @Transactional
    public void revoke(Family family, UUID deviceId) {
        DeviceToken token = deviceTokenRepository.findByIdAndFamily(deviceId, family)
                .orElseThrow(() -> new ResourceNotFoundException("Device", deviceId));
        if (token.getRevokedAt() == null) {
            token.setRevokedAt(Instant.now(clock));
            deviceTokenRepository.save(token);
        }
    }

    /** Device type of homelab scripts: they may call only the extension API (`/api/ext/**`). */
    public static final String AUTOMATION = "AUTOMATION";

    /**
     * Authenticates an opaque `fh_dev_...` token.
     *
     * @param rawToken the bearer token as sent
     * @return the active device (with its family and type), or empty if unknown or revoked
     */
    @Transactional
    public Optional<DeviceToken> authenticate(String rawToken) {
        if (rawToken == null || !rawToken.startsWith(TOKEN_PREFIX)) {
            return Optional.empty();
        }
        Optional<DeviceToken> found = deviceTokenRepository.findByTokenHashAndRevokedAtIsNull(sha256Hex(rawToken));
        if (found.isEmpty()) {
            return Optional.empty();
        }
        DeviceToken device = found.get();
        Instant now = Instant.now(clock);
        if (device.getLastUsedAt() == null || Duration.between(device.getLastUsedAt(), now).compareTo(LAST_USED_TOUCH_INTERVAL) >= 0) {
            device.setLastUsedAt(now);
            deviceTokenRepository.save(device);
        }
        return Optional.of(device);
    }

    /** Public: starts a 10-minute TV-style pairing session for a fresh wall screen. */
    @Transactional
    public PairingStartResponse startPairing(String deviceName, String deviceType) {
        String cleanName = (deviceName == null || deviceName.isBlank()) ? "Kitchen Wall" : deviceName.trim();
        String normalizedType = normalizeType(deviceType == null || deviceType.isBlank() ? "KIOSK" : deviceType);
        Instant now = Instant.now(clock);

        PairingCode pairing = new PairingCode();
        pairing.setCode(generateSixDigitCode());
        pairing.setDeviceName(cleanName);
        pairing.setDeviceType(normalizedType);
        pairing.setCreatedAt(now);
        pairing.setExpiresAt(now.plus(PAIRING_TTL));
        PairingCode saved = pairingCodeRepository.save(pairing);
        return new PairingStartResponse(saved.getId(), saved.getCode(), saved.getExpiresAt());
    }

    /** Authenticated parent: approves a waiting 6-digit code and mints its device token. */
    @Transactional
    public DeviceSummary approvePairing(Family family, String rawCode, String overrideName) {
        String code = normalizeCode(rawCode);
        PairingCode pairing = pairingCodeRepository.findByCode(code)
                .orElseThrow(() -> new BadRequestException("Pairing code not found or expired."));
        Instant now = Instant.now(clock);
        if (pairing.getExpiresAt().isBefore(now) || pairing.getClaimedAt() != null || pairing.getApprovedAt() != null) {
            throw new BadRequestException("Pairing code has already been used or expired.");
        }
        String finalName = (overrideName != null && !overrideName.isBlank())
                ? overrideName.trim()
                : pairing.getDeviceName();
        IssuedDevice issued = issue(family, finalName, pairing.getDeviceType());
        pairing.setFamily(family);
        pairing.setIssuedToken(issued.token());
        pairing.setApprovedAt(now);
        pairingCodeRepository.save(pairing);
        return issued.device();
    }

    /** Public: polled by the waiting wall display; returns the token ONCE when approved. */
    @Transactional
    public PairingPollResponse pollPairing(UUID pairingId, String rawCode) {
        String code = normalizeCode(rawCode);
        PairingCode pairing = pairingCodeRepository.findByIdAndCode(pairingId, code)
                .orElseThrow(() -> new ResourceNotFoundException("Pairing session", pairingId));
        Instant now = Instant.now(clock);
        if (pairing.getExpiresAt().isBefore(now)) {
            return new PairingPollResponse("EXPIRED", null, null);
        }
        if (pairing.getApprovedAt() == null || pairing.getFamily() == null) {
            return new PairingPollResponse("PENDING", null, null);
        }
        if (pairing.getClaimedAt() != null || pairing.getIssuedToken() == null) {
            return new PairingPollResponse("CLAIMED", null, null);
        }
        String token = pairing.getIssuedToken();
        pairing.setIssuedToken(null);
        pairing.setClaimedAt(now);
        pairingCodeRepository.save(pairing);
        return new PairingPollResponse("APPROVED", token, FamilyMapper.toDto(pairing.getFamily()));
    }

    private static String normalizeType(String type) {
        String up = (type == null ? "KIOSK" : type.trim().toUpperCase(Locale.ROOT));
        if (!ALLOWED_TYPES.contains(up)) {
            throw new BadRequestException("Device type must be KIOSK, PHONE, or AUTOMATION.");
        }
        return up;
    }

    private static String normalizeCode(String raw) {
        if (raw == null) return "";
        String digits = raw.replaceAll("[^0-9]", "");
        if (digits.length() == 6) {
            return digits.substring(0, 3) + "-" + digits.substring(3);
        }
        return raw.trim();
    }

    private static String generateSixDigitCode() {
        int n = 100_000 + RANDOM.nextInt(900_000);
        String s = String.valueOf(n);
        return s.substring(0, 3) + "-" + s.substring(3);
    }

    private static String generateRawToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return TOKEN_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String sha256Hex(String value) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
