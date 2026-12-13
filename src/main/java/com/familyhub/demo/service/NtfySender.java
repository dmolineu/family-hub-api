package com.familyhub.demo.service;

/** Sends one push notification to an ntfy topic URL. */
public interface NtfySender {
    boolean send(String topicUrl, String title, String body, String clickUrl, String tags, String bearerToken);
}
