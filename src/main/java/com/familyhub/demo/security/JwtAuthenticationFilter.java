package com.familyhub.demo.security;

import com.familyhub.demo.model.Family;
import com.familyhub.demo.service.DeviceTokenService;
import com.familyhub.demo.service.FamilyService;
import com.familyhub.demo.service.JwtService;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Signs requests in from a family JWT or an opaque device token (`fh_dev_...`).
 * Automation device tokens (homelab scripts) count only on the extension API.
 */
@Component
@Slf4j
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    public static final String JWT_ERROR_ATTRIBUTE = "jwt-error";
    private static final String AUTHORIZATION_HEADER = "Authorization";
    /** The only paths an AUTOMATION device token may call (user, 2026-12-13). */
    static final String EXTENSION_API_PREFIX = "/api/ext/";

    private final JwtService jwtService;
    private final FamilyService familyService;
    // Absent in @WebMvcTest slices, which don't load the device-token service.
    private final ObjectProvider<DeviceTokenService> deviceTokenService;

    /**
     * @param jwtService          validates family JWTs
     * @param familyService       loads the JWT's family
     * @param deviceTokenService  validates device tokens, when the service is present
     */
    public JwtAuthenticationFilter(JwtService jwtService, FamilyService familyService,
                                   ObjectProvider<DeviceTokenService> deviceTokenService) {
        this.jwtService = jwtService;
        this.familyService = familyService;
        this.deviceTokenService = deviceTokenService;
    }


    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {

        // Check incoming request for JWT in header
        String token = resolveToken(request);

        // Attempt authentication
        if (token != null && SecurityContextHolder.getContext().getAuthentication() == null) {
            DeviceTokenService devices = deviceTokenService.getIfAvailable();
            if (token.startsWith(DeviceTokenService.TOKEN_PREFIX) && devices != null) {
                devices.authenticate(token)
                        .filter(device -> mayCall(device.getDeviceType(), request))
                        .ifPresent(device -> {
                            Family family = device.getFamily();
                            UsernamePasswordAuthenticationToken auth =
                                    new UsernamePasswordAuthenticationToken(family, null, family.getAuthorities());
                            auth.setDetails(device);
                            SecurityContextHolder.getContext().setAuthentication(auth);
                        });
            } else {
                try {
                    // 1.) validate
                    String uuid = jwtService.extractSubject(token);
                    Family family = familyService.findFamilyById(UUID.fromString(uuid));
                    // A password change bumps the version; tokens from before it no longer sign in.
                    if (jwtService.extractPasswordVersion(token) != family.getPasswordVersion()) {
                        throw new JwtException("Token was issued before the last password change");
                    }

                    // 2.) Set security context
                    UsernamePasswordAuthenticationToken auth =
                            new UsernamePasswordAuthenticationToken(family, null, family.getAuthorities());

                    SecurityContextHolder.getContext().setAuthentication(auth);
                } catch (JwtException e) {
                    // Store error in request object
                    log.debug("JWT validation failed: {}", e.getMessage());
                    request.setAttribute(JWT_ERROR_ATTRIBUTE, e);
                } catch (Exception e) {
                    log.warn("Unexpected error during authentication", e);
                }
            }
        }
        filterChain.doFilter(request, response);
    }

    /** Automation tokens stay on the extension API; wall and phone tokens go anywhere. */
    private static boolean mayCall(String deviceType, HttpServletRequest request) {
        if (!DeviceTokenService.AUTOMATION.equals(deviceType)) {
            return true;
        }
        boolean allowed = request.getRequestURI().startsWith(EXTENSION_API_PREFIX);
        if (!allowed) {
            log.info("Automation token refused outside the extension API: {}", request.getRequestURI());
        }
        return allowed;
    }

    private String resolveToken(HttpServletRequest request) {
        String bearerToken = request.getHeader(AUTHORIZATION_HEADER);
        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7);
        }
        return null;
    }
}