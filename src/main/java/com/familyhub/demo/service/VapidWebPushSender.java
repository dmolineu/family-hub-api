package com.familyhub.demo.service;

import com.familyhub.demo.config.PushProperties;
import com.familyhub.demo.model.PushSubscription;
import lombok.extern.slf4j.Slf4j;
import nl.martijndwars.webpush.Notification;
import nl.martijndwars.webpush.PushService;
import org.apache.http.HttpResponse;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.Security;

/** Sends RFC 8291 encrypted Web Push messages signed with the configured VAPID keypair. */
@Slf4j
@Component
public class VapidWebPushSender implements WebPushSender {
    private final PushProperties properties;
    private volatile PushService cachedService;

    public VapidWebPushSender(PushProperties properties) {
        this.properties = properties;
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
    }

    @Override
    public Result send(PushSubscription subscription, String jsonPayload) {
        if (!properties.isConfigured()) {
            return Result.DISABLED;
        }
        try {
            PushService service = pushService();
            Notification notification = new Notification(
                    subscription.getEndpoint(),
                    subscription.getP256dh(),
                    subscription.getAuth(),
                    jsonPayload.getBytes(StandardCharsets.UTF_8)
            );
            HttpResponse response = service.send(notification);
            int status = response.getStatusLine().getStatusCode();
            if (status >= 200 && status < 300) {
                return Result.SENT;
            }
            if (status == 404 || status == 410) {
                log.info("Push subscription expired ({}), endpoint={}", status, subscription.getEndpoint());
                return Result.GONE;
            }
            log.warn("Push endpoint returned HTTP {}, endpoint={}", status, subscription.getEndpoint());
            return Result.FAILED;
        } catch (Exception ex) {
            log.warn("Web Push send failed for subscription {}: {}", subscription.getId(), ex.getMessage());
            return Result.FAILED;
        }
    }

    private PushService pushService() throws Exception {
        PushService existing = cachedService;
        if (existing != null) {
            return existing;
        }
        synchronized (this) {
            if (cachedService == null) {
                cachedService = new PushService(
                        properties.getVapidPublicKey().trim(),
                        properties.getVapidPrivateKey().trim(),
                        properties.getSubject().trim()
                );
            }
            return cachedService;
        }
    }
}
