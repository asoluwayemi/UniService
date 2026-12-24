package com.uniservice.bulkmessages.sms;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A generic SMS gateway: posts {@code {"to": ..., "from": <sender ID>, "message": ...}} as JSON to the configured URL,
 * with the API key in a header. Field and header names are settings, so most gateways fit. Any 2xx answer counts as
 * sent. The key never appears in logs or in failure reasons: anything echoed back by the provider is cleaned first.
 */
@Slf4j
public class HttpSmsSender implements SmsSender {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final SmsProperties props;
    private final HttpClient client;

    public HttpSmsSender(SmsProperties props) {
        this(props, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(Math.max(1, props.getTimeoutSeconds()))).build());
    }

    HttpSmsSender(SmsProperties props, HttpClient client) {
        if (props.getUrl() == null || props.getUrl().isBlank()) {
            throw new IllegalStateException("app.sms.url must be set when app.sms.provider=http");
        }
        this.props = props;
        this.client = client;
    }

    @Override
    public void send(String phone, String text) {
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put(props.getToField(), phone);
        payload.put(props.getFromField(), props.getSenderId());
        payload.put(props.getMessageField(), text);
        HttpResponse<String> response;
        try {
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(props.getUrl().trim()))
                    .timeout(Duration.ofSeconds(Math.max(1, props.getTimeoutSeconds())))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(payload), StandardCharsets.UTF_8));
            if (props.hasApiKey()) {
                request.header(props.getApiKeyHeader(), (props.getApiKeyPrefix() == null ? "" : props.getApiKeyPrefix()) + props.getApiKey());
            }
            response = client.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SmsSendException("Interrupted while sending");
        } catch (Exception e) {
            String reason = "Could not reach the SMS provider: " + clean(e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : " " + e.getMessage()));
            log.warn("SMS to {} failed: {}", LogOnlySmsSender.mask(phone), reason);
            throw new SmsSendException(reason);
        }
        int status = response.statusCode();
        if (status < 200 || status >= 300) {
            String body = response.body() == null ? "" : response.body().strip();
            String reason = "The SMS provider answered " + status + (body.isEmpty() ? "" : ": " + clean(body));
            log.warn("SMS to {} failed: {}", LogOnlySmsSender.mask(phone), reason);
            throw new SmsSendException(reason);
        }
    }

    /** Removes the API key from any text and keeps it short. */
    String clean(String text) {
        String out = text;
        if (props.hasApiKey()) out = out.replace(props.getApiKey(), "***");
        out = out.replaceAll("\\s+", " ");
        return out.length() > 200 ? out.substring(0, 197) + "..." : out;
    }

    @Override
    public String name() { return "http"; }

    @Override
    public boolean delivers() { return true; }
}
