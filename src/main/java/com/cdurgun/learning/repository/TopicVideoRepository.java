package com.cdurgun.learning.repository;

import com.cdurgun.learning.domain.Language;
import com.cdurgun.learning.domain.TopicVideo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface TopicVideoRepository extends JpaRepository<TopicVideo, Long> {

    @Query("""
            SELECT v FROM TopicVideo v
            WHERE v.topic.id = :topicId
              AND (v.language IS NULL OR v.language = :language)
            ORDER BY v.position ASC, v.id ASC
            """)
    List<TopicVideo> findForTopicAndLanguage(@Param("topicId") Long topicId,
                                             @Param("language") Language language);
}
