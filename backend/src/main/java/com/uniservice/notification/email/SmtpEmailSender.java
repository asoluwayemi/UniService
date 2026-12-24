package com.uniservice.notification.email;

import jakarta.mail.Authenticator;
import jakarta.mail.Message;
import jakarta.mail.PasswordAuthentication;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.activation.DataHandler;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.internet.MimeUtility;
import jakarta.mail.util.ByteArrayDataSource;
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
                Transport.send(build(to, subject, body, null));
            } catch (Exception e) {
                log.warn("Could not send notification email to {}: {}", to, e.getMessage());
            }
        });
    }

    @Override
    public void deliver(String to, String subject, String body, EmailAttachment attachment) {
        try {
            Transport.send(build(to, subject, body, attachment));
        } catch (Exception e) {
            throw new IllegalStateException("The mail server did not accept it: " + e.getMessage(), e);
        }
    }

    private MimeMessage build(String to, String subject, String body, EmailAttachment attachment) throws Exception {
        MimeMessage message = new MimeMessage(session);
        message.setFrom(new InternetAddress(props.getFrom(), props.getFromName(), StandardCharsets.UTF_8.name()));
        message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(to));
        message.setSubject(subject, StandardCharsets.UTF_8.name());
        if (attachment == null) {
            message.setText(body, StandardCharsets.UTF_8.name());
        } else {
            MimeBodyPart text = new MimeBodyPart();
            text.setText(body, StandardCharsets.UTF_8.name());
            MimeBodyPart file = new MimeBodyPart();
            String type = attachment.contentType() == null ? "application/octet-stream" : attachment.contentType();
            file.setDataHandler(new DataHandler(new ByteArrayDataSource(attachment.content(), type)));
            file.setFileName(MimeUtility.encodeText(attachment.filename(), StandardCharsets.UTF_8.name(), null));
            MimeMultipart parts = new MimeMultipart();
            parts.addBodyPart(text);
            parts.addBodyPart(file);
            message.setContent(parts);
        }
        message.setSentDate(new Date());
        return message;
    }

    @Override
    public void close() {
        executor.shutdown();
    }
}
