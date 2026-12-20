package com.uniservice.announcements.repository;

import com.uniservice.announcements.entity.Announcement;
import com.uniservice.announcements.entity.AnnouncementStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AnnouncementRepository extends JpaRepository<Announcement, Long> {
    List<Announcement> findTop300ByOrderByCreatedAtDesc();
    List<Announcement> findByStatusOrderByPublishedAtDesc(AnnouncementStatus status);
}
