package com.cdurgun.learning.web;

import java.time.LocalDate;

/**
 * Ders sayfasında (lite YouTube facade, bölüm sekmeleri ve {@code VideoObject} JSON-LD)
 * gösterilecek tek bir video kaydının görünüm modeli.
 */
public record LessonVideoView(
        int position,
        String youtubeVideoId,
        String title,
        String fullTitle,
        String audioLanguage,
        LocalDate uploadDate
) {
}
