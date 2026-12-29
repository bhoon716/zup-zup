package bhoon.sugang_helper.seatalert.notification.repository;

import bhoon.sugang_helper.seatalert.notification.entity.SeatNotificationOutbox;
import bhoon.sugang_helper.seatalert.notification.enums.SeatNotificationOutboxStatus;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface SeatNotificationOutboxRepository extends JpaRepository<SeatNotificationOutbox, Long> {

    @Transactional(readOnly = true, timeout = 10)
    @QueryHints(@QueryHint(name = "jakarta.persistence.query.timeout", value = "5000"))
    @Query("select count(o) as depth, min(o.createdAt) as oldestPendingAt from SeatNotificationOutbox o where o.status = :status")
    PendingBacklog findPendingBacklog(@Param("status") SeatNotificationOutboxStatus status);

    interface PendingBacklog {
        long getDepth();

        LocalDateTime getOldestPendingAt();
    }

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from SeatNotificationOutbox o where o.id = :id")
    Optional<SeatNotificationOutbox> findByIdForUpdate(@Param("id") Long id);

    @Query("select o.id from SeatNotificationOutbox o where o.status = :status order by o.createdAt, o.id")
    List<Long> findIdsByStatus(@Param("status") SeatNotificationOutboxStatus status, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from SeatNotificationOutbox o where o.id in :ids and o.status = :status order by o.id")
    List<SeatNotificationOutbox> findByIdsAndStatusForUpdate(@Param("ids") List<Long> ids,
                                                            @Param("status") SeatNotificationOutboxStatus status);
}
