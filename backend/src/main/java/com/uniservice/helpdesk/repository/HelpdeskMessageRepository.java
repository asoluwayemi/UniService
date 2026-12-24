package com.uniservice.helpdesk.repository;

import com.uniservice.helpdesk.entity.HelpdeskMessage;
import org.springframework.data.jpa.repository.JpaRepository;

public interface HelpdeskMessageRepository extends JpaRepository<HelpdeskMessage, Long> {}
