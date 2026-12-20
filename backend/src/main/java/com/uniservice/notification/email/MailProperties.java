package com.uniservice.notification.email;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * SMTP settings for notification emails. Email is off unless {@code app.mail.enabled=true} and a host is set; in-app
 * notifications work either way.
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.mail")
public class MailProperties {
    private boolean enabled = false;
    private String host;
    private int port = 587;
    private String username;
    private String password;
    /** Use STARTTLS (port 587). Set false for plain SMTP or when using implicit TLS via {@link #ssl}. */
    private boolean starttls = true;
    /** Implicit TLS (port 465). */
    private boolean ssl = false;
    private String from = "no-reply@uniservice.local";
    private String fromName = "UniService";
    /** Base URL of the web app, used to turn notification links into full links in emails. */
    private String appUrl = "http://localhost:5173";

    public boolean isConfigured() {
        return enabled && host != null && !host.isBlank();
    }
}
