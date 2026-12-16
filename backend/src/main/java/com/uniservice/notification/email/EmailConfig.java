package com.uniservice.notification.email;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Slf4j
@Configuration
public class EmailConfig {

    @Bean
    EmailSender emailSender(MailProperties props) {
        if (props.isConfigured()) {
            log.info("Notification emails are on (SMTP {}:{})", props.getHost(), props.getPort());
            return new SmtpEmailSender(props);
        }
        log.info("Notification emails are off; set app.mail.enabled=true and app.mail.host to turn them on");
        return (to, subject, body) -> { };
    }
}
