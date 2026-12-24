package com.uniservice.notification.email;

/** Sends a plain-text email. Implementations must not throw: email is best-effort next to in-app notifications. */
public interface EmailSender {
    void send(String to, String subject, String body);

    /**
     * Sends now, on the calling thread, with an optional attachment (null for none), for callers that record the
     * outcome (bulk HR messages). Throws with a readable reason when the mail server does not accept it. The default,
     * used when email is off, always refuses.
     */
    default void deliver(String to, String subject, String body, EmailAttachment attachment) {
        throw new IllegalStateException("Email is not set up on this server");
    }

    /** A file to attach to an email. */
    record EmailAttachment(String filename, String contentType, byte[] content) {}
}
