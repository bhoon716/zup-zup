package bhoon.sugang_helper.seatalert.notification.service;

import bhoon.sugang_helper.audit.api.AuditRecorder;
import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.common.api.web.PageableGuard;
import bhoon.sugang_helper.identity.api.users.CurrentUserQuery;
import bhoon.sugang_helper.seatalert.api.NotificationChannel;
import bhoon.sugang_helper.seatalert.notification.dto.response.AdminNotificationDeliveryResponse;
import bhoon.sugang_helper.seatalert.notification.entity.SeatNotificationDelivery;
import bhoon.sugang_helper.seatalert.notification.enums.SeatNotificationDeliveryStatus;
import bhoon.sugang_helper.seatalert.notification.repository.SeatNotificationDeliveryRepository;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminNotificationDeliveryService {

    private final SeatNotificationDeliveryRepository deliveryRepository;
    private final AuditRecorder adminAuditRecorder;
    private final CurrentUserQuery currentUserQuery;

    public Page<AdminNotificationDeliveryResponse> getDeadLetters(Pageable pageable) {
        return deliveryRepository.findByStatusOrderByDeadLetteredAtDescIdDesc(
                        SeatNotificationDeliveryStatus.DLQ, PageableGuard.requireBounded(pageable))
                .map(AdminNotificationDeliveryResponse::from);
    }

    public AdminNotificationDeliveryResponse getDelivery(Long deliveryId) {
        return AdminNotificationDeliveryResponse.from(findDelivery(deliveryId));
    }

    public Long getCurrentAdminId() {
        return currentUserQuery.requireCurrentUser().id();
    }

    @Transactional
    public AdminNotificationDeliveryResponse replay(Long adminId, Long deliveryId, boolean forceSentReplay) {
        SeatNotificationDelivery delivery = deliveryRepository.findByIdForUpdate(deliveryId)
                .orElseThrow(() -> new CustomException(ErrorCode.NOT_FOUND));
        if (delivery.getChannel() == NotificationChannel.WEB
                && delivery.getDeviceId() == SeatNotificationDelivery.NO_DEVICE) {
            throw new CustomException(ErrorCode.NOTIFICATION_DELIVERY_REPLAY_NOT_ALLOWED);
        }
        SeatNotificationDeliveryStatus previousStatus = delivery.getStatus();
        if (previousStatus != SeatNotificationDeliveryStatus.DLQ
                && !(previousStatus == SeatNotificationDeliveryStatus.SENT && forceSentReplay)) {
            throw new CustomException(ErrorCode.NOTIFICATION_DELIVERY_REPLAY_NOT_ALLOWED);
        }

        int attemptsBefore = delivery.getAttempts();
        delivery.replay(LocalDateTime.now());
        delivery.getOutbox().markProcessing();
        adminAuditRecorder.recordDeliveryReplay(adminId, deliveryId, previousStatus.name(), attemptsBefore);
        return AdminNotificationDeliveryResponse.from(delivery);
    }

    private SeatNotificationDelivery findDelivery(Long deliveryId) {
        return deliveryRepository.findWithOutboxById(deliveryId)
                .orElseThrow(() -> new CustomException(ErrorCode.NOT_FOUND));
    }

}
