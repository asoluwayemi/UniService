package com.uniservice.bulkmessages.repository;

import com.uniservice.bulkmessages.entity.BulkMessage;
import com.uniservice.bulkmessages.entity.BulkMessageStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface BulkMessageRepository extends JpaRepository<BulkMessage, Long> {
    List<BulkMessage> findTop200ByOrderByCreatedAtDesc();

    List<BulkMessage> findByStatusInOrderByIdAsc(Collection<BulkMessageStatus> statuses);
}
