package com.familyhub.demo.service;

import com.familyhub.demo.dto.LearnSiteRequest;
import com.familyhub.demo.dto.LearnSiteResponse;
import com.familyhub.demo.exception.BadRequestException;
import com.familyhub.demo.exception.ResourceNotFoundException;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.model.LearnSite;
import com.familyhub.demo.repository.FamilyMemberRepository;
import com.familyhub.demo.repository.LearnSiteRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * The family's Learn list (plan PLAN-2026-12-13-learn-sites.md): anyone may read it, and
 * only a parent (the 5-minute unlock, once a parent has a PIN) may change it. Kids can't
 * type addresses; this list is the only way a site reaches the Learn screen.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LearnSiteService {

    private final LearnSiteRepository siteRepository;
    private final FamilyMemberRepository familyMemberRepository;
    private final ParentPinService parentPinService;
    private final Clock clock;

    /** Every site, switched off ones too (parents manage them), in the parents' order. */
    public List<LearnSiteResponse> list(Family family) {
        return siteRepository.findByFamilyOrderBySortOrderAscCreatedAtAsc(family).stream()
                .map(LearnSiteResponse::toDto)
                .toList();
    }

    /**
     * Adds a site at the end of the list.
     *
     * @throws org.springframework.security.access.AccessDeniedException without a parent's unlock (403)
     * @throws BadRequestException       for an address that isn't http or https (400)
     * @throws ResourceNotFoundException for a member of another family (404)
     */
    @Transactional
    public LearnSiteResponse create(Family family, LearnSiteRequest request, String parentPass) {
        parentPinService.requireParentPassIfConfigured(family, parentPass);
        LearnSite site = new LearnSite();
        site.setFamily(family);
        site.setSortOrder(siteRepository.nextSortOrder(family));
        site.setCreatedAt(Instant.now(clock));
        apply(family, site, request);
        LearnSite saved = siteRepository.save(site);
        log.info("Learn site added, familyId={}, siteId={}", family.getId(), saved.getId());
        return LearnSiteResponse.toDto(saved);
    }

    /**
     * Replaces a site's details.
     *
     * @throws ResourceNotFoundException for a site or member of another family (404)
     */
    @Transactional
    public LearnSiteResponse update(Family family, UUID id, LearnSiteRequest request, String parentPass) {
        parentPinService.requireParentPassIfConfigured(family, parentPass);
        LearnSite site = find(family, id);
        apply(family, site, request);
        return LearnSiteResponse.toDto(siteRepository.save(site));
    }

    /** Removes a site; sessions already started keep its name. */
    @Transactional
    public void delete(Family family, UUID id, String parentPass) {
        parentPinService.requireParentPassIfConfigured(family, parentPass);
        siteRepository.delete(find(family, id));
        log.info("Learn site removed, familyId={}, siteId={}", family.getId(), id);
    }

    /** A site of this family, for starting a session. */
    LearnSite find(Family family, UUID id) {
        return siteRepository.findByIdAndFamily(id, family)
                .orElseThrow(() -> new ResourceNotFoundException("Learn site", id));
    }

    private void apply(Family family, LearnSite site, LearnSiteRequest request) {
        site.setTitle(request.title().trim());
        site.setUrl(webAddress(request.url()));
        site.setCategory(blankToNull(request.category()));
        site.setIcon(blankToNull(request.icon()));
        if (request.enabled() != null) site.setEnabled(request.enabled());
        Set<UUID> members = new LinkedHashSet<>();
        for (UUID memberId : request.memberIds() == null ? List.<UUID>of() : request.memberIds()) {
            familyMemberRepository.findById(memberId)
                    .filter(m -> m.getFamily().getId().equals(family.getId()))
                    .orElseThrow(() -> new ResourceNotFoundException("Family Member", memberId));
            members.add(memberId);
        }
        site.getMemberIds().clear();
        site.getMemberIds().addAll(members);
    }

    /** Only http and https with a host: a tile must never run script or open a local file. */
    static String webAddress(String raw) {
        String url = raw == null ? "" : raw.trim();
        try {
            URI uri = new URI(url);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if ((scheme.equals("http") || scheme.equals("https")) && uri.getHost() != null) {
                return url;
            }
        } catch (URISyntaxException e) {
            // falls through to the message below
        }
        throw new BadRequestException("Enter a full web address starting with https://");
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
