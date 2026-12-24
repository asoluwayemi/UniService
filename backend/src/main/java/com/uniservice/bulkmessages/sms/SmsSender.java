package com.uniservice.bulkmessages.sms;

/** Sends one text message. Chosen by {@code app.sms.provider}; see {@link SmsConfig}. */
public interface SmsSender {

    /** Sends on the calling thread; throws {@link SmsSendException} with a safe reason when it fails. */
    void send(String phone, String text);

    /** Short name stored with each message, e.g. {@code log} or {@code http}. */
    String name();

    /** False when messages are only written to the log. */
    boolean delivers();
}
