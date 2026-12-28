package bhoon.sugang_helper.seatalert.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import bhoon.sugang_helper.identity.api.notifications.NotificationRecipients;
import bhoon.sugang_helper.seatalert.api.NotificationChannel;
import bhoon.sugang_helper.seatalert.notification.entity.SeatNotificationDelivery;
import bhoon.sugang_helper.seatalert.notification.entity.SeatNotificationOutbox;
import bhoon.sugang_helper.seatalert.notification.repository.SeatNotificationDeliveryRepository;
import bhoon.sugang_helper.seatalert.notification.repository.SeatNotificationOutboxRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@DataJpaTest
@Import({SeatNotificationDeliveryStateService.class, SimpleMeterRegistry.class})
@MockitoBean(types = {NotificationRecipients.class, NotificationChannelPolicy.class, InboxWebPushNotices.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SeatNotificationDeliveryClaimTest {

    @Autowired
    private SeatNotificationOutboxRepository outboxRepository;

    @Autowired
    private SeatNotificationDeliveryRepository deliveryRepository;

    @Autowired
    private SeatNotificationDeliveryStateService deliveryStateService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    @DisplayName("경쟁하는 작업자는 같은 발송 작업을 한 번만 선점한다")
    void competingWorkersClaimTheSameDeliveryOnlyOnce() throws Exception {

        TransactionTemplate setupTransaction = new TransactionTemplate(transactionManager);


        setupTransaction.executeWithoutResult(status -> {
            SeatNotificationOutbox outbox = outboxRepository.save(SeatNotificationOutbox.builder()
                    .courseKey("course-key")
                    .courseName("Course")
                    .previousSeats(0)
                    .currentSeats(1)
                    .build());
            deliveryRepository.save(SeatNotificationDelivery.builder()
                    .outbox(outbox)
                    .userId(1L)
                    .channel(NotificationChannel.EMAIL)
                    .build());
        });


        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> first = executor.submit(claimTask(ready, start));
            Future<Boolean> second = executor.submit(claimTask(ready, start));
            ready.await();
            start.countDown();

            assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(true, false);
        } finally {
            executor.shutdownNow();
        }
    }

    private Callable<Boolean> claimTask(CountDownLatch ready, CountDownLatch start) {
        return () -> {
            ready.countDown();
            start.await();
            return !deliveryStateService.claimReadyDeliveries(1).isEmpty();
        };
    }
}
