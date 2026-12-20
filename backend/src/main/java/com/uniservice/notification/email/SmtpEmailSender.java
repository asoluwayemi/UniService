package com.uniservice.notification.email;

import jakarta.mail.Authenticator;
import jakarta.mail.Message;
import jakarta.mail.PasswordAuthentication;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Sends over SMTP on a background thread, so a slow or unreachable mail server never delays or fails a request. */
@Slf4j
public class SmtpEmailSender implements EmailSender, AutoCloseable {

    private final MailProperties props;
    private final Session session;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "notification-email");
        t.setDaemon(true);
        return t;
    });

    public SmtpEmailSender(MailProperties props) {
        this.props = props;
        Properties p = new Properties();
        p.put("mail.smtp.host", props.getHost());
        p.put("mail.smtp.port", String.valueOf(props.getPort()));
        p.put("mail.smtp.connectiontimeout", "10000");
        p.put("mail.smtp.timeout", "10000");
        p.put("mail.smtp.writetimeout", "10000");
        boolean auth = props.getUsername() != null && !props.getUsername().isBlank();
        p.put("mail.smtp.auth", String.valueOf(auth));
        p.put("mail.smtp.starttls.enable", String.valueOf(props.isStarttls()));
        p.put("mail.smtp.ssl.enable", String.valueOf(props.isSsl()));
        this.session = auth
                ? Session.getInstance(p, new Authenticator() {
                    @Override
                    protected PasswordAuthentication getPasswordAuthentication() {
                        return new PasswordAuthentication(props.getUsername(), props.getPassword());
                    }
                })
                : Session.getInstance(p);
    }

    @Override
    public void send(String to, String subject, String body) {
        executor.submit(() -> {
            try {
                MimeMessage message = new MimeMessage(session);
                message.setFrom(new InternetAddress(props.getFrom(), props.getFromName(), StandardCharsets.UTF_8.name()));
                message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(to));
                message.setSubject(subject, StandardCharsets.UTF_8.name());
                message.setText(body, StandardCharsets.UTF_8.name());
                message.setSentDate(new Date());
                Transport.send(message);
            } catch (Exception e) {
                log.warn("Could not send notification email to {}: {}", to, e.getMessage());
            }
        });
    }

    @Override
    public void close() {
        executor.shutdown();
    }
}
