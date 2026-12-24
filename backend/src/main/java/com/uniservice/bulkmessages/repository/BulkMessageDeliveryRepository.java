package com.uniservice.bulkmessages.repository;

import com.uniservice.bulkmessages.entity.BulkMessage;
import com.uniservice.bulkmessages.entity.BulkMessageDelivery;
import com.uniservice.bulkmessages.entity.DeliveryStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface BulkMessageDeliveryRepository extends JpaRepository<BulkMessageDelivery, Long> {
    List<BulkMessageDelivery> findByMessageOrderByIdAsc(BulkMessage message);

    List<BulkMessageDelivery> findByMessageAndStatusOrderByIdAsc(BulkMessage message, DeliveryStatus status, Pageable page);

    List<BulkMessageDelivery> findByMessageAndStatus(BulkMessage message, DeliveryStatus status);

    long countByMessageAndStatus(BulkMessage message, DeliveryStatus status);

    /** Rows of message id, channel, status and count, for the history list. */
    @Query("select d.message.id, d.channel, d.status, count(d) from BulkMessageDelivery d where d.message.id in :ids "
            + "group by d.message.id, d.channel, d.status")
    List<Object[]> countsFor(List<Long> ids);
}
