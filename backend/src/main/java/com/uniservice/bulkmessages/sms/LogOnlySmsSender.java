package com.uniservice.bulkmessages.sms;

import lombok.extern.slf4j.Slf4j;

/** The default: records that an SMS would have gone out, without sending anything. Used in development and tests. */
@Slf4j
public class LogOnlySmsSender implements SmsSender {

    @Override
    public void send(String phone, String text) {
        log.info("SMS (log only, not sent) to {}: {} character(s), {} segment(s)",
                mask(phone), text.length(), SmsSegments.of(text).segments());
        log.debug("SMS (log only) text: {}", text);
    }

    @Override
    public String name() { return "log"; }

    @Override
    public boolean delivers() { return false; }

    /** Keeps the last three digits only, so the log does not hold full phone numbers. */
    static String mask(String phone) {
        if (phone == null) return "";
        String p = phone.trim();
        return p.length() <= 3 ? "***" : "*".repeat(p.length() - 3) + p.substring(p.length() - 3);
    }
}
