package com.uniservice.notification.service;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.notification.email.EmailSender;
import com.uniservice.notification.email.MailProperties;
import com.uniservice.branding.service.BrandingService;
import com.uniservice.notification.entity.Notification;
import com.uniservice.notification.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository repository;
    private final UserRepository userRepository;
    private final EmailSender emailSender;
    private final MailProperties mailProperties;
    private final BrandingService branding;

    public Notification notify(User recipient, String message, String link) {
        if (!recipient.isNotificationsEnabled()) {
            return null;
        }
        Notification notification = Notification.builder()
                .recipient(recipient)
                .message(message)
                .link(link)
                .read(false)
                .build();
        Notification saved = repository.save(notification);
        email(recipient, message, link);
        return saved;
    }

    /** Emails a copy of the notification once the surrounding transaction, if any, has committed. */
    private void email(User recipient, String message, String link) {
        String to = recipient.getEmail();
        if (to == null || to.isBlank()) {
            return;
        }
        String subject = branding.displayName() + ": " + (message.length() > 90 ? message.substring(0, 87) + "..." : message);
        String body = emailBody(recipient, message, link);
        Runnable send = () -> emailSender.send(to, subject, body);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send.run();
                }
            });
        } else {
            send.run();
        }
    }

    String emailBody(User recipient, String message, String link) {
        String name = recipient.getFirstName() != null && !recipient.getFirstName().isBlank()
                ? recipient.getFirstName() : recipient.getUsername();
        StringBuilder body = new StringBuilder("Hello ").append(name).append(",\n\n").append(message).append("\n");
        if (link != null && !link.isBlank()) {
            String base = mailProperties.getAppUrl().replaceAll("/+$", "");
            body.append("\nOpen it here: ").append(base).append(link.startsWith("/") ? link : "/" + link).append("\n");
        }
        body.append("\nYou are receiving this because notifications are on for your " + branding.displayName() + " account. ")
                .append("You can turn them off from the notifications menu.\n");
        return body.toString();
    }

    public List<Notification> listMine(User user) {
        return repository.findByRecipientOrderByCreatedAtDesc(user);
    }

    public long unreadCount(User user) {
        return repository.countByRecipientAndReadFalse(user);
    }

    public void markRead(Long notificationId, User user) {
        Notification notification = repository.findById(notificationId).orElseThrow();
        if (!notification.getRecipient().getId().equals(user.getId())) {
            throw new AccessDeniedException("This notification does not belong to you");
        }
        notification.setRead(true);
        repository.save(notification);
    }

    public boolean getPreference(User user) {
        return user.isNotificationsEnabled();
    }

    @Transactional
    public boolean updatePreference(User user, boolean enabled) {
        user.setNotificationsEnabled(enabled);
        userRepository.save(user);
        return enabled;
    }
}
