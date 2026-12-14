package com.familyhub.demo.controller;

import com.familyhub.demo.dto.ApiResponse;
import com.familyhub.demo.dto.ExtensionDtos.FeedResponse;
import com.familyhub.demo.dto.ExtensionDtos.NoticeRequest;
import com.familyhub.demo.dto.ExtensionDtos.TileChoiceRequest;
import com.familyhub.demo.dto.ExtensionDtos.TileResponse;
import com.familyhub.demo.dto.ExtensionDtos.WidgetsRequest;
import com.familyhub.demo.model.DeviceToken;
import com.familyhub.demo.model.Family;
import com.familyhub.demo.service.DeviceTokenService;
import com.familyhub.demo.service.ExtensionService;
import com.familyhub.demo.service.ParentPinService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The extension API. Writes live under {@code /api/ext/} and take only AUTOMATION device
 * tokens, which in turn reach nothing else (see JwtAuthenticationFilter). The wall's read
 * sits outside that prefix, so a home-lab script's token can push tiles but never read
 * the family's data back.
 */
@RestController
public class ExtensionController {
    private final ExtensionService extensionService;

    /** @param extensionService stores and serves tiles and notices */
    public ExtensionController(ExtensionService extensionService) {
        this.extensionService = extensionService;
    }

    /** Replaces one source's tiles. */
    @PutMapping("/api/ext/sources/{source}/widgets")
    public ResponseEntity<Void> replaceWidgets(@PathVariable String source, @RequestBody WidgetsRequest request,
                                               @AuthenticationPrincipal Family family, Authentication auth) {
        requireAutomation(auth);
        extensionService.replaceWidgets(family, source, request);
        return ResponseEntity.noContent().build();
    }

    /** Raises or refreshes a notice. */
    @PostMapping("/api/ext/sources/{source}/notifications")
    public ResponseEntity<Void> raiseNotice(@PathVariable String source, @RequestBody NoticeRequest request,
                                            @AuthenticationPrincipal Family family, Authentication auth) {
        requireAutomation(auth);
        extensionService.raiseNotice(family, source, request);
        return ResponseEntity.noContent().build();
    }

    /** Clears a notice. */
    @DeleteMapping("/api/ext/sources/{source}/notifications/{key}")
    public ResponseEntity<Void> clearNotice(@PathVariable String source, @PathVariable String key,
                                            @AuthenticationPrincipal Family family, Authentication auth) {
        requireAutomation(auth);
        extensionService.clearNotice(family, source, key);
        return ResponseEntity.noContent().build();
    }

    /** What the wall's Home strip shows. */
    @GetMapping("/api/extensions")
    public ResponseEntity<ApiResponse<FeedResponse>> feed(@AuthenticationPrincipal Family family) {
        return ResponseEntity.ok(new ApiResponse<>(extensionService.feed(family), ""));
    }

    /** Every current tile with whether the wall shows it, for the parent's picker in Settings. */
    @GetMapping("/api/extensions/tiles")
    public ResponseEntity<ApiResponse<List<TileResponse>>> tiles(@AuthenticationPrincipal Family family) {
        return ResponseEntity.ok(new ApiResponse<>(extensionService.tiles(family), ""));
    }

    /** A parent shows or hides one tile (parent unlock). */
    @PutMapping("/api/extensions/tiles/{source}/{key}")
    public ResponseEntity<Void> chooseTile(@PathVariable String source, @PathVariable String key,
                                           @RequestBody TileChoiceRequest request,
                                           @AuthenticationPrincipal Family family,
                                           @RequestHeader(value = ParentPinService.PARENT_PASS_HEADER,
                                                   required = false) String parentPass) {
        extensionService.chooseTile(family, source, key, request == null ? null : request.visible(), parentPass);
        return ResponseEntity.noContent().build();
    }

    /** Scripts write through their own token, so a stolen wall or phone token can't fake a power cut. */
    private static void requireAutomation(Authentication auth) {
        if (!(auth.getDetails() instanceof DeviceToken device)
                || !DeviceTokenService.AUTOMATION.equals(device.getDeviceType())) {
            throw new AccessDeniedException("Only an automation device token may write to the extension API.");
        }
    }
}
