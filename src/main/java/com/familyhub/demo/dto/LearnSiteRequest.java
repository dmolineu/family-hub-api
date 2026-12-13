package com.familyhub.demo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/**
 * A parent adding or changing a Learn site. Only http and https addresses are taken, so a
 * tile can't run script. {@code memberIds} empty means everyone sees it.
 */
public record LearnSiteRequest(
        @NotBlank(message = "Give the site a name") @Size(max = 60, message = "A name is at most 60 characters")
        String title,
        @NotBlank(message = "Enter the site's address") @Size(max = 500, message = "An address is at most 500 characters")
        String url,
        @Size(max = 30, message = "A category is at most 30 characters") String category,
        @Size(max = 16, message = "Use one emoji for the icon") String icon,
        /** Left out on a new site: on. */
        Boolean enabled,
        List<UUID> memberIds
) {
}
