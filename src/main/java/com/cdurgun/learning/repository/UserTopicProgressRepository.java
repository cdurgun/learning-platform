package com.cdurgun.learning.repository;

import com.cdurgun.learning.domain.UserTopicProgress;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface UserTopicProgressRepository extends JpaRepository<UserTopicProgress, Long> {

    /**
     * Giriş yapmış kullanıcının tamamladığı tüm derslerin slug listesi (tek sorgu, entity
     * yüklemesi yok). Menü, kurs, anasayfa ve ders sayfalarının tamamı bu sonucu paylaşır.
     */
    @Query("""
            SELECT p.topic.slug
            FROM UserTopicProgress p
            WHERE p.user.email = :email
            """)
    List<String> findCompletedTopicSlugsByUserEmail(@Param("email") String email);

    boolean existsByUserIdAndTopicId(Long userId, Long topicId);

    /**
     * Çift tıklama/eşzamanlı isteklerde {@code DataIntegrityViolationException} ile
     * transaction'ı zehirlemeden atomik, idempotent ekleme.
     */
    @Modifying
    @Query(value = """
            INSERT INTO user_topic_progress (user_id, topic_id, completed_at)
            VALUES (:userId, :topicId, :completedAt)
            ON CONFLICT (user_id, topic_id) DO NOTHING
            """, nativeQuery = true)
    int insertIgnore(@Param("userId") Long userId,
                     @Param("topicId") Long topicId,
                     @Param("completedAt") LocalDateTime completedAt);

    @Modifying
    @Query("""
            DELETE FROM UserTopicProgress p
            WHERE p.user.id = :userId AND p.topic.id = :topicId
            """)
    int deleteByUserIdAndTopicId(@Param("userId") Long userId, @Param("topicId") Long topicId);
}
