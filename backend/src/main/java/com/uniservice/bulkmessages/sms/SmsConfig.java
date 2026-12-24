package com.uniservice.bulkmessages.sms;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Slf4j
@Configuration
public class SmsConfig {

    @Bean
    SmsSender smsSender(SmsProperties props) {
        if (props.isHttp()) {
            log.info("SMS is on through the HTTP gateway at {} (sender ID {}, API key {})", host(props.getUrl()),
                    props.getSenderId(), props.hasApiKey() ? "set" : "not set");
            return new HttpSmsSender(props);
        }
        log.info("SMS is in log-only mode: nothing is sent. Set app.sms.provider=http and app.sms.url to send.");
        return new LogOnlySmsSender();
    }

    /** Only the host, so a key passed in the URL never reaches the log. */
    static String host(String url) {
        try {
            String h = java.net.URI.create(url.trim()).getHost();
            return h == null ? "(no host)" : h;
        } catch (RuntimeException e) {
            return "(invalid URL)";
        }
    }
}
