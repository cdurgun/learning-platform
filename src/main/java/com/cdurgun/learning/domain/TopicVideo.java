package com.cdurgun.learning.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

/**
 * Bir derse bağlı YouTube video kaydı (tekli video ya da çok bölümlü video serisinin bir parçası).
 *
 * <p>{@code language == null} ise video ortaktır ve dersin yayında olan tüm dillerinde gösterilir
 * (ör. İngilizce anlatımlı, Türkçe altyazıyla izlenebilen videolar). {@code language} doluysa video
 * yalnızca o dildeki ders sayfasında yer alır. {@code audioLanguage}, videonun gerçek konuşma
 * dilidir ve {@code VideoObject.inLanguage} ile altyazı rozetini belirler.</p>
 */
@Entity
@Table(name = "topic_video")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TopicVideo {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "topic_id", nullable = false)
    private Topic topic;

    @Column(length = 5)
    private Language language;

    @Column(nullable = false)
    private int position;

    @Column(name = "youtube_video_id", nullable = false, length = 20)
    private String youtubeVideoId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(name = "audio_language", nullable = false, length = 5)
    private Language audioLanguage;

    @Column(name = "upload_date", nullable = false)
    private LocalDate uploadDate;
}
