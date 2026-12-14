package com.familyhub.demo.plex;

/** A poster's bytes and their media type. */
public record PlexImage(byte[] bytes, String contentType) {
}
