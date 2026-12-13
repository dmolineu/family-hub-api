package com.familyhub.demo.dto;

import com.familyhub.demo.model.LearnSite;
import com.familyhub.demo.model.LearnSiteKind;

import java.util.List;
import java.util.UUID;

/** One site on the Learn list. */
public record LearnSiteResponse(UUID id, String title, String url, String category, String icon,
                                LearnSiteKind kind, int sortOrder, boolean enabled, List<UUID> memberIds) {
    /** Maps a stored site. */
    public static LearnSiteResponse toDto(LearnSite s) {
        return new LearnSiteResponse(s.getId(), s.getTitle(), s.getUrl(), s.getCategory(), s.getIcon(),
                s.getKind(), s.getSortOrder(), s.isEnabled(), List.copyOf(s.getMemberIds()));
    }
}
