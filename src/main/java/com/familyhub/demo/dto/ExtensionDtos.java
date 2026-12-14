package com.familyhub.demo.dto;

import com.familyhub.demo.model.ExtNotice;
import com.familyhub.demo.model.ExtWidget;

import java.time.Instant;
import java.util.List;

/** Request and response bodies of the extension API and the wall's feed of it. */
public final class ExtensionDtos {
    private ExtensionDtos() {
    }

    /**
     * One tile a script sends.
     *
     * @param ttlSeconds     how long it shows without a fresh push; null means 15 minutes
     * @param defaultVisible false keeps it off the wall until a parent picks it in Settings; null means shown
     */
    public record WidgetRequest(String key, String title, String value, String detail, String icon, String tone,
                                Integer ttlSeconds, Boolean defaultVisible) {
        /** The shape before tiles could start hidden. */
        public WidgetRequest(String key, String title, String value, String detail, String icon, String tone,
                             Integer ttlSeconds) {
            this(key, title, value, detail, icon, tone, ttlSeconds, null);
        }
    }

    /** A tile as Settings lists it, with whether the wall shows it. */
    public record TileResponse(String source, String key, String title, String value, String icon,
                               boolean visible) {
    }

    /** A parent's show/hide choice for one tile. */
    public record TileChoiceRequest(Boolean visible) {
    }

    /** A source's full set of tiles; it replaces whatever that source sent before. */
    public record WidgetsRequest(List<WidgetRequest> widgets) {
    }

    /**
     * A notice a script raises; sending the same key again updates it without a second push.
     *
     * @param severity   "high" pushes to parents when it first appears; "normal" (the default) only shows
     * @param ttlSeconds how long it stays up without a fresh push; null means 6 hours
     */
    public record NoticeRequest(String key, String title, String body, String severity, Integer ttlSeconds) {
    }

    /** A tile as the wall shows it. */
    public record WidgetResponse(String source, String key, String title, String value, String detail, String icon,
                                 String tone, Instant updatedAt, Instant expiresAt) {
        /** Maps a stored tile. */
        public static WidgetResponse of(ExtWidget w) {
            return new WidgetResponse(w.getSource(), w.getWidgetKey(), w.getTitle(), w.getValue(), w.getDetail(),
                    w.getIcon(), w.getTone(), w.getUpdatedAt(), w.getExpiresAt());
        }
    }

    /** A notice as the wall shows it. */
    public record NoticeResponse(String source, String key, String title, String body, String severity,
                                 Instant createdAt, Instant expiresAt) {
        /** Maps a stored notice. */
        public static NoticeResponse of(ExtNotice n) {
            return new NoticeResponse(n.getSource(), n.getNoticeKey(), n.getTitle(), n.getBody(), n.getSeverity(),
                    n.getCreatedAt(), n.getExpiresAt());
        }
    }

    /** Everything the extension scripts currently show. */
    public record FeedResponse(List<WidgetResponse> widgets, List<NoticeResponse> notices) {
    }
}
