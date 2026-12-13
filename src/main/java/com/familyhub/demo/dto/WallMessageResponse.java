package com.familyhub.demo.dto;

import com.familyhub.demo.model.WallMessage;

import java.time.Instant;
import java.util.UUID;

/** A message the wall shows (and reads aloud once per screen). */
public record WallMessageResponse(UUID id, String text, UUID fromMemberId, String fromName, Instant createdAt,
                                  String drawingDataUrl) {

    /** Maps a stored message. */
    public static WallMessageResponse toDto(WallMessage message) {
        return new WallMessageResponse(
                message.getId(),
                message.getText(),
                message.getFromMember() == null ? null : message.getFromMember().getId(),
                message.getFromName(),
                message.getCreatedAt(),
                message.getDrawingDataUrl());
    }
}
