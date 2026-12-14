package com.familyhub.demo.service;

import com.familyhub.demo.dto.ExtensionDtos.FeedResponse;
import com.familyhub.demo.dto.ExtensionDtos.NoticeRequest;
import com.familyhub.demo.dto.ExtensionDtos.NoticeResponse;
import com.familyhub.demo.dto.ExtensionDtos.TileResponse;
import com.familyhub.demo.dto.ExtensionDtos.WidgetRequest;
import com.familyhub.demo.dto.ExtensionDtos.WidgetResponse;
import com.familyhub.demo.dto.ExtensionDtos.WidgetsRequest;
import com.familyhub.demo.exception.BadRequestException;
import com.familyhub.demo.model.ExtNotice;
import com.familyhub.demo.model.ExtWidget;
import com.familyhub.demo.model.ExtWidgetChoice;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.repository.ExtNoticeRepository;
import com.familyhub.demo.repository.ExtWidgetChoiceRepository;
import com.familyhub.demo.repository.ExtWidgetRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.regex.Pattern;

/**
 * Tiles and notices that home-lab scripts push through the extension API, and the wall's
 * read of them. Everything expires on its own: a script that dies must not leave a stale
 * "pump running" or "on battery" on the wall, so scripts re-send on every run instead of
 * the wall trusting the last word forever.
 */
@Slf4j
@Service
@Transactional(readOnly = true)
public class ExtensionService {
    static final Duration DEFAULT_WIDGET_TTL = Duration.ofMinutes(15);
    static final Duration MAX_WIDGET_TTL = Duration.ofHours(24);
    static final Duration DEFAULT_NOTICE_TTL = Duration.ofHours(6);
    static final Duration MAX_NOTICE_TTL = Duration.ofDays(7);
    static final Duration MIN_TTL = Duration.ofMinutes(1);
    static final int MAX_WIDGETS_PER_SOURCE = 8;

    /** Lower-case slugs, so a source or key is safe in a URL and a log line. */
    private static final Pattern SLUG = Pattern.compile("[a-z0-9][a-z0-9-]{0,39}");
    /** Icons the wall knows how to draw; anything else would show as a blank square. */
    static final Set<String> ICONS = Set.of("pool", "battery", "plug", "power", "thermometer", "water", "info",
            "alert");
    static final Set<String> TONES = Set.of("ok", "warn", "alert");
    static final Set<String> SEVERITIES = Set.of("normal", "high");
    private static final String TOPIC = "extensions";

    private final ExtWidgetRepository widgetRepository;
    private final ExtNoticeRepository noticeRepository;
    private final ExtWidgetChoiceRepository choiceRepository;
    private final ParentPinService parentPinService;
    private final AlertDispatchService alertDispatchService;
    private final FamilyEventBus eventBus;
    private final Clock clock;

    /**
     * @param widgetRepository     stored tiles
     * @param noticeRepository     stored notices
     * @param choiceRepository     parents' show/hide choices per tile
     * @param parentPinService     checks the parent unlock for a choice
     * @param alertDispatchService pushes high notices to parents
     * @param eventBus             tells open walls to refetch
     * @param clock                decides what has expired
     */
    public ExtensionService(ExtWidgetRepository widgetRepository, ExtNoticeRepository noticeRepository,
                            ExtWidgetChoiceRepository choiceRepository, ParentPinService parentPinService,
                            AlertDispatchService alertDispatchService, FamilyEventBus eventBus, Clock clock) {
        this.widgetRepository = widgetRepository;
        this.noticeRepository = noticeRepository;
        this.choiceRepository = choiceRepository;
        this.parentPinService = parentPinService;
        this.alertDispatchService = alertDispatchService;
        this.eventBus = eventBus;
        this.clock = clock;
    }

    /**
     * Replaces one source's tiles with the set just sent.
     *
     * @throws BadRequestException for a bad source, key, icon, tone, length or expiry (400)
     */
    @Transactional
    public void replaceWidgets(Family family, String source, WidgetsRequest request) {
        requireSlug("Source", source);
        List<WidgetRequest> widgets = request == null || request.widgets() == null ? List.of() : request.widgets();
        if (widgets.size() > MAX_WIDGETS_PER_SOURCE) {
            throw new BadRequestException("A source may send at most " + MAX_WIDGETS_PER_SOURCE + " tiles.");
        }
        if (widgets.stream().map(WidgetRequest::key).distinct().count() != widgets.size()) {
            throw new BadRequestException("Each tile of a source needs its own key.");
        }
        Instant now = Instant.now(clock);
        List<ExtWidget> rows = new java.util.ArrayList<>();
        for (int i = 0; i < widgets.size(); i++) {
            rows.add(toWidget(family, source, widgets.get(i), i, now));
        }
        widgetRepository.deleteSource(family.getId(), source);
        widgetRepository.flush();
        widgetRepository.saveAll(rows);
        eventBus.publish(family.getId(), TOPIC);
    }

    /**
     * Raises or refreshes a notice. A high notice pushes to parents only when it is new
     * (or its earlier copy had expired or been cleared), so a script that re-sends
     * "on battery" every minute pushes once.
     *
     * @throws BadRequestException for a bad source, key, severity, length or expiry (400)
     */
    @Transactional
    public void raiseNotice(Family family, String source, NoticeRequest request) {
        requireSlug("Source", source);
        if (request == null) {
            throw new BadRequestException("Send a notice.");
        }
        requireSlug("Key", request.key());
        String title = requireText("Title", request.title(), 80);
        String body = optionalText("Body", request.body(), 280);
        String severity = request.severity() == null ? "normal" : request.severity();
        if (!SEVERITIES.contains(severity)) {
            throw new BadRequestException("Severity must be one of " + SEVERITIES + ".");
        }
        Duration ttl = ttl(request.ttlSeconds(), DEFAULT_NOTICE_TTL, MAX_NOTICE_TTL);
        Instant now = Instant.now(clock);

        ExtNotice notice = noticeRepository.findByFamilyIdAndSourceAndNoticeKey(family.getId(), source, request.key())
                .orElse(null);
        boolean isNew = notice == null || !notice.getExpiresAt().isAfter(now);
        if (notice == null) {
            notice = new ExtNotice();
            notice.setFamilyId(family.getId());
            notice.setSource(source);
            notice.setNoticeKey(request.key());
        }
        if (isNew) {
            notice.setCreatedAt(now);
        }
        notice.setTitle(title);
        notice.setBody(body);
        notice.setSeverity(severity);
        notice.setUpdatedAt(now);
        notice.setExpiresAt(now.plus(ttl));
        noticeRepository.save(notice);
        eventBus.publish(family.getId(), TOPIC);

        if (isNew) {
            log.info("Extension notice raised, source={}, key={}, severity={}, familyId={}",
                    source, request.key(), severity, family.getId());
            if ("high".equals(severity)) {
                alertDispatchService.notifyParents(family, title, body == null ? "" : body, "/",
                        "familyhub-ext-" + source + "-" + request.key());
            }
        }
    }

    /** Clears a notice, e.g. when the power is back; clearing one that is gone is fine. */
    @Transactional
    public void clearNotice(Family family, String source, String key) {
        requireSlug("Source", source);
        requireSlug("Key", key);
        noticeRepository.findByFamilyIdAndSourceAndNoticeKey(family.getId(), source, key)
                .ifPresent(notice -> {
                    noticeRepository.delete(notice);
                    eventBus.publish(family.getId(), TOPIC);
                    log.info("Extension notice cleared, source={}, key={}, familyId={}", source, key, family.getId());
                });
    }

    /** What the wall shows now: unexpired tiles a parent hasn't hidden, and notices. */
    public FeedResponse feed(Family family) {
        Instant now = Instant.now(clock);
        Map<String, Boolean> choices = choices(family);
        List<WidgetResponse> widgets = widgetRepository
                .findByFamilyIdAndExpiresAtAfterOrderBySourceAscSortOrderAsc(family.getId(), now)
                .stream().filter(w -> visible(w, choices)).map(WidgetResponse::of).toList();
        List<NoticeResponse> notices = noticeRepository
                .findByFamilyIdAndExpiresAtAfterOrderByCreatedAtDesc(family.getId(), now)
                .stream().map(NoticeResponse::of).toList();
        return new FeedResponse(widgets, notices);
    }

    /** Every tile showing now or hidden by choice, for the parent's picker in Settings. */
    public List<TileResponse> tiles(Family family) {
        Map<String, Boolean> choices = choices(family);
        return widgetRepository
                .findByFamilyIdAndExpiresAtAfterOrderBySourceAscSortOrderAsc(family.getId(), Instant.now(clock))
                .stream()
                .map(w -> new TileResponse(w.getSource(), w.getWidgetKey(), w.getTitle(), w.getValue(), w.getIcon(),
                        visible(w, choices)))
                .toList();
    }

    /**
     * A parent shows or hides one tile. The choice is kept even while the tile is gone
     * (a plug offline), so it applies again when the tile comes back.
     *
     * @throws BadRequestException       for a bad source or key, or no choice (400)
     * @throws org.springframework.security.access.AccessDeniedException without the parent unlock when a PIN is set (403)
     */
    @Transactional
    public void chooseTile(Family family, String source, String key, Boolean visible, String parentPass) {
        requireSlug("Source", source);
        requireSlug("Key", key);
        if (visible == null) {
            throw new BadRequestException("Say whether the tile shows (visible true or false).");
        }
        parentPinService.requireParentPassIfConfigured(family, parentPass);
        ExtWidgetChoice choice = choiceRepository.findByFamilyIdAndSourceAndWidgetKey(family.getId(), source, key)
                .orElseGet(() -> {
                    ExtWidgetChoice fresh = new ExtWidgetChoice();
                    fresh.setFamilyId(family.getId());
                    fresh.setSource(source);
                    fresh.setWidgetKey(key);
                    return fresh;
                });
        choice.setVisible(visible);
        choice.setUpdatedAt(Instant.now(clock));
        choiceRepository.save(choice);
        eventBus.publish(family.getId(), TOPIC);
    }

    private Map<String, Boolean> choices(Family family) {
        return choiceRepository.findByFamilyId(family.getId()).stream()
                .collect(Collectors.toMap(c -> c.getSource() + "/" + c.getWidgetKey(), ExtWidgetChoice::isVisible));
    }

    private static boolean visible(ExtWidget w, Map<String, Boolean> choices) {
        return choices.getOrDefault(w.getSource() + "/" + w.getWidgetKey(), w.isDefaultVisible());
    }

    private ExtWidget toWidget(Family family, String source, WidgetRequest w, int order, Instant now) {
        if (w == null) {
            throw new BadRequestException("Tile " + (order + 1) + " is empty.");
        }
        requireSlug("Key", w.key());
        String icon = w.icon() == null ? "info" : w.icon();
        if (!ICONS.contains(icon)) {
            throw new BadRequestException("Icon must be one of " + ICONS + ".");
        }
        String tone = w.tone() == null ? "ok" : w.tone();
        if (!TONES.contains(tone)) {
            throw new BadRequestException("Tone must be one of " + TONES + ".");
        }
        ExtWidget row = new ExtWidget();
        row.setFamilyId(family.getId());
        row.setSource(source);
        row.setWidgetKey(w.key());
        row.setTitle(requireText("Title", w.title(), 40));
        row.setValue(requireText("Value", w.value(), 60));
        row.setDetail(optionalText("Detail", w.detail(), 120));
        row.setIcon(icon);
        row.setTone(tone);
        row.setSortOrder(order);
        row.setUpdatedAt(now);
        row.setExpiresAt(now.plus(ttl(w.ttlSeconds(), DEFAULT_WIDGET_TTL, MAX_WIDGET_TTL)));
        row.setDefaultVisible(w.defaultVisible() == null || w.defaultVisible());
        return row;
    }

    private static Duration ttl(Integer seconds, Duration fallback, Duration max) {
        if (seconds == null) {
            return fallback;
        }
        Duration ttl = Duration.ofSeconds(seconds);
        if (ttl.compareTo(MIN_TTL) < 0 || ttl.compareTo(max) > 0) {
            throw new BadRequestException("ttlSeconds must be between " + MIN_TTL.toSeconds() + " and "
                    + max.toSeconds() + ".");
        }
        return ttl;
    }

    private static void requireSlug(String what, String value) {
        if (value == null || !SLUG.matcher(value).matches()) {
            throw new BadRequestException(what + " must be lower-case letters, digits and dashes (1-40).");
        }
    }

    private static String requireText(String what, String value, int max) {
        String clean = value == null ? "" : value.strip();
        if (clean.isEmpty() || clean.length() > max) {
            throw new BadRequestException(what + " must be 1-" + max + " characters.");
        }
        return clean;
    }

    private static String optionalText(String what, String value, int max) {
        String clean = value == null ? "" : value.strip();
        if (clean.length() > max) {
            throw new BadRequestException(what + " must be at most " + max + " characters.");
        }
        return clean.isEmpty() ? null : clean;
    }
}
