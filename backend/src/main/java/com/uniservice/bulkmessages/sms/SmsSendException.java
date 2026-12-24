package com.uniservice.bulkmessages.sms;

/** An SMS could not be sent. The message is safe to store and show: it never contains the API key. */
public class SmsSendException extends RuntimeException {
    public SmsSendException(String message) {
        super(message);
    }
}
