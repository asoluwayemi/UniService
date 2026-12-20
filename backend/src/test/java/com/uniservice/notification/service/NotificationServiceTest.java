package com.uniservice.notification.service;

import com.uniservice.auth.entity.User;
import com.uniservice.auth.repository.UserRepository;
import com.uniservice.notification.email.EmailSender;
import com.uniservice.notification.email.MailProperties;
import com.uniservice.branding.service.BrandingService;
import com.uniservice.notification.entity.Notification;
import com.uniservice.notification.repository.NotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock private NotificationRepository repository;
    @Mock private UserRepository userRepository;
    @Mock private EmailSender emailSender;
    @Mock private BrandingService branding;
    private final MailProperties mailProperties = new MailProperties();

    private NotificationService service;

    private User owner;

    @BeforeEach
    void setUp() {
        mailProperties.setAppUrl("https://hr.example.edu/");
        service = new NotificationService(repository, userRepository, emailSender, mailProperties, branding);
        lenient().when(branding.displayName()).thenReturn("UniService");
        owner = new User();
        owner.setId(1L);
        owner.setUsername("jdoe");
    }

    @Test
    void unreadCount_delegatesToRepository() {
        when(repository.countByRecipientAndReadFalse(owner)).thenReturn(3L);

        assertThat(service.unreadCount(owner)).isEqualTo(3L);
    }

    @Test
    void markRead_marksNotificationRead_whenOwnedByCaller() {
        Notification notification = Notification.builder().recipient(owner).message("hi").read(false).build();
        notification.setId(9L);
        when(repository.findById(9L)).thenReturn(Optional.of(notification));

        service.markRead(9L, owner);

        assertThat(notification.isRead()).isTrue();
        verify(repository).save(notification);
    }

    @Test
    void markRead_throwsAccessDenied_whenNotOwnedByCaller() {
        User someoneElse = new User();
        someoneElse.setId(2L);
        Notification notification = Notification.builder().recipient(someoneElse).message("hi").read(false).build();
        notification.setId(9L);
        when(repository.findById(9L)).thenReturn(Optional.of(notification));

        assertThatThrownBy(() -> service.markRead(9L, owner))
                .isInstanceOf(AccessDeniedException.class);

        verify(repository, never()).save(any());
    }

    @Test
    void notify_savesNotification_whenRecipientHasNotificationsEnabled() {
        owner.setNotificationsEnabled(true);

        service.notify(owner, "hello", "/somewhere");

        verify(repository).save(any(Notification.class));
    }

    @Test
    void notify_skipsSave_whenRecipientHasNotificationsDisabled() {
        owner.setNotificationsEnabled(false);

        Notification result = service.notify(owner, "hello", "/somewhere");

        assertThat(result).isNull();
        verify(repository, never()).save(any());
    }

    @Test
    void updatePreference_persistsFlagOnUser() {
        boolean result = service.updatePreference(owner, false);

        assertThat(result).isFalse();
        assertThat(owner.isNotificationsEnabled()).isFalse();
        verify(userRepository).save(owner);
    }

    @Test
    void notify_emailsACopyWithAFullLink_whenRecipientHasAnEmailAddress() {
        owner.setNotificationsEnabled(true);
        owner.setEmail("jdoe@example.edu");
        owner.setFirstName("Jane");

        service.notify(owner, "Your leave was approved", "/leave");

        verify(emailSender).send(eq("jdoe@example.edu"), eq("UniService: Your leave was approved"),
                argThat(body -> body.startsWith("Hello Jane,") && body.contains("Your leave was approved")
                        && body.contains("https://hr.example.edu/leave")));
    }

    @Test
    void notify_sendsNoEmail_whenRecipientHasNoEmailAddress() {
        owner.setNotificationsEnabled(true);

        service.notify(owner, "hello", "/somewhere");

        verify(emailSender, never()).send(any(), any(), any());
    }

    @Test
    void notify_sendsNoEmail_whenRecipientHasNotificationsDisabled() {
        owner.setNotificationsEnabled(false);
        owner.setEmail("jdoe@example.edu");

        service.notify(owner, "hello", "/somewhere");

        verify(emailSender, never()).send(any(), any(), any());
    }

    @Test
    void emailBody_fallsBackToUsername_andOmitsTheLinkWhenThereIsNone() {
        String body = service.emailBody(owner, "Query issued", null);

        assertThat(body).startsWith("Hello jdoe,").doesNotContain("Open it here");
    }
}
