package com.familyhub.demo.dto;

import com.familyhub.demo.model.PointRequest;

import java.time.Instant;
import java.util.UUID;

/** One waiting ad-hoc point request. */
public record PointRequestResponse(
        UUID id,
        UUID memberId,
        String memberName,
        int points,
        String reason,
        Instant requestedAt
) {
    public static PointRequestResponse toDto(PointRequest request) {
        return new PointRequestResponse(
                request.getId(),
                request.getMember().getId(),
                request.getMember().getName(),
                request.getPoints(),
                request.getReason(),
                request.getRequestedAt()
        );
    }
}
