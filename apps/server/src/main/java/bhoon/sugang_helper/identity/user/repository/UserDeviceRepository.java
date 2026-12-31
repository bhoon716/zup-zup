package bhoon.sugang_helper.identity.user.repository;

import bhoon.sugang_helper.identity.user.entity.UserDevice;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserDeviceRepository extends JpaRepository<UserDevice, Long> {
    List<UserDevice> findByUserId(Long userId);

    List<UserDevice> findByUserIdIn(List<Long> userIds);

    Optional<UserDevice> findByToken(String token);

    @Query("select d.userId from UserDevice d where d.token = :token")
    Optional<Long> findOwnerIdByToken(@Param("token") String token);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from UserDevice d where d.token = :token")
    Optional<UserDevice> findByTokenForUpdate(@Param("token") String token);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from UserDevice d where d.id = :deviceId")
    Optional<UserDevice> findByIdForUpdate(@Param("deviceId") Long deviceId);

    @Modifying
    @Query("delete from UserDevice d where d.userId = :userId")
    void deleteAllByUserId(@Param("userId") Long userId);
}
