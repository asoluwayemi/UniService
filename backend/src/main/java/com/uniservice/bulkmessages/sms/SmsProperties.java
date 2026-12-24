package com.uniservice.bulkmessages.sms;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * SMS settings ({@code app.sms.*}). The provider is {@code log} (write to the server log, send nothing) unless set to
 * {@code http}, which posts each message as JSON to {@link #url}. The API key comes from the environment (see
 * application.properties: {@code SMS_API_KEY}); it is never logged, returned by the API or shown in the app.
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.sms")
public class SmsProperties {
    /** {@code log} or {@code http}. */
    private String provider = "log";
    private String url;
    private String apiKey;
    /** Header the key is sent in, and what goes before it (e.g. {@code Authorization} and {@code Bearer }). */
    private String apiKeyHeader = "Authorization";
    private String apiKeyPrefix = "Bearer ";
    /** Sender ID shown on the phone (often at most 11 letters, registered with the provider). */
    private String senderId = "UniService";
    /** JSON field names in the request body, to fit the provider's API. */
    private String toField = "to";
    private String fromField = "from";
    private String messageField = "message";
    private int timeoutSeconds = 15;
    /** The longest SMS HR may send, in segments of 160 characters (153 each once it is split). */
    private int maxSegments = 3;

    public boolean isHttp() {
        return "http".equalsIgnoreCase(provider == null ? "" : provider.trim());
    }

    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }

    /** Never includes the key. */
    @Override
    public String toString() {
        return "SmsProperties[provider=" + provider + ", url=" + url + ", senderId=" + senderId
                + ", apiKey=" + (hasApiKey() ? "(set)" : "(not set)") + "]";
    }
}
