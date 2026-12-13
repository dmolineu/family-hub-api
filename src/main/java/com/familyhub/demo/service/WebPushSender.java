package com.familyhub.demo.service;

import com.familyhub.demo.model.PushSubscription;

/** Sends one encrypted Web Push message to a subscribed browser/PWA endpoint. */
public interface WebPushSender {
    enum Result {
        SENT,
        GONE,
        FAILED,
        DISABLED
    }

    Result send(PushSubscription subscription, String jsonPayload);
}
