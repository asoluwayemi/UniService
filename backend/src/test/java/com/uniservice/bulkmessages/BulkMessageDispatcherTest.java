package com.uniservice.bulkmessages;

import com.uniservice.bulkmessages.service.BulkMessageWorker;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.time.Duration;
import java.util.List;

import static org.mockito.Mockito.*;

class BulkMessageDispatcherTest {

    @Test
    void sendsEachDueMessageInBatchesInTheBackground() {
        BulkMessageWorker worker = mock(BulkMessageWorker.class);
        when(worker.dueMessageIds()).thenReturn(List.of(5L, 6L));
        when(worker.sendBatch(5L, 2)).thenReturn(2, 1, 0);
        when(worker.sendBatch(6L, 2)).thenThrow(new IllegalStateException("database is down"));
        var dispatcher = new com.uniservice.bulkmessages.service.BulkMessageDispatcher(worker, 2, 0);

        dispatcher.kick();

        verify(worker, timeout(Duration.ofSeconds(5).toMillis())).finishIfDone(5L);
        InOrder order = inOrder(worker);
        order.verify(worker).prepare(5L);
        order.verify(worker, times(3)).sendBatch(5L, 2);
        order.verify(worker).finishIfDone(5L);
        verify(worker, timeout(5000)).prepare(6L);
        verify(worker, never()).finishIfDone(6L); // a failure on one message does not stop the others or loop
    }
}
