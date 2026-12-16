package com.uniservice.notification.email;

/** Sends a plain-text email. Implementations must not throw: email is best-effort next to in-app notifications. */
public interface EmailSender {
    void send(String to, String subject, String body);
}
