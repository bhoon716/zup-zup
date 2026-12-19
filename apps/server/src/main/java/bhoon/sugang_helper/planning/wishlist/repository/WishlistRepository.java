package bhoon.sugang_helper.planning.wishlist.repository;

import bhoon.sugang_helper.planning.wishlist.entity.Wishlist;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WishlistRepository extends JpaRepository<Wishlist, Long> {

    List<Wishlist> findByUserId(Long userId);

    Optional<Wishlist> findByUserIdAndCourseKey(Long userId, String courseKey);

    @Modifying
    @Query(value = """
            INSERT INTO wishlists (user_id, course_key, created_at, updated_at)
            VALUES (:userId, :courseKey, :now, :now)
            ON DUPLICATE KEY UPDATE course_key = :courseKey
            """, nativeQuery = true)
    void upsertCanonicalKey(
            @Param("userId") Long userId,
            @Param("courseKey") String courseKey,
            @Param("now") LocalDateTime now
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT w FROM Wishlist w WHERE w.userId = :userId AND w.courseKey = :courseKey")
    Optional<Wishlist> findByOwnerAndCourseKeyForUpdate(@Param("userId") Long userId,
                                                        @Param("courseKey") String courseKey);

    @Modifying
    @Query("DELETE FROM Wishlist w WHERE w.userId = :userId AND w.courseKey = :courseKey")
    void deleteByOwnerAndCourseKey(@Param("userId") Long userId, @Param("courseKey") String courseKey);

    void deleteAllByUserId(Long userId);
}
