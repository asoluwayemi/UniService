package com.uniservice.announcements.repository;

import com.uniservice.announcements.entity.Announcement;
import com.uniservice.announcements.entity.AnnouncementRead;
import com.uniservice.auth.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface AnnouncementReadRepository extends JpaRepository<AnnouncementRead, Long> {
    List<AnnouncementRead> findByUser(User user);
    List<AnnouncementRead> findByAnnouncement(Announcement announcement);
    Optional<AnnouncementRead> findByAnnouncementAndUser(Announcement announcement, User user);

    /** Per announcement: [announcementId, readers, readers who confirmed]. */
    @Query("select r.announcement.id, count(r), count(r.acknowledgedAt) from AnnouncementRead r group by r.announcement.id")
    List<Object[]> countsByAnnouncement();
}
