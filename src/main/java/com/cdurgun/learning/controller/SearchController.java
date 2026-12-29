package com.cdurgun.learning.controller;

import com.cdurgun.learning.domain.Language;
import com.cdurgun.learning.repository.NavigationRow;
import com.cdurgun.learning.repository.TopicTranslationRepository;
import com.cdurgun.learning.service.CatalogNames;
import com.cdurgun.learning.web.SummaryFormatter;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Site içi hızlı ders arama modalı ({@code static/js/search.js}) için hafif JSON dizini.
 * Sayfa ilk açıldığında çağrılmaz; yalnızca ziyaretçi aramayı ilk açtığında ({@code Ctrl+K}
 * veya arama butonu) tek sefer çekilip istemci belleğinde tutulur.
 *
 * <p>Veri kaynağı {@link TopicTranslationRepository#findPublishedNavigationRows} ile sidebar
 * navigasyonunun kullandığı tek sorguluk projection'dır; böylece yalnızca istenen dilde
 * yayında olan ({@code published = true}) dersler döner.</p>
 */
@RestController
public class SearchController {

    private final TopicTranslationRepository topicTranslationRepository;
    private final CatalogNames catalogNames;

    public SearchController(TopicTranslationRepository topicTranslationRepository, CatalogNames catalogNames) {
        this.topicTranslationRepository = topicTranslationRepository;
        this.catalogNames = catalogNames;
    }

    @GetMapping(value = "/{lang:en|tr}/api/search-index", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<SearchEntry>> searchIndex(@PathVariable String lang) {
        Language language = Language.fromCode(lang);
        List<NavigationRow> rows = topicTranslationRepository.findPublishedNavigationRows(language);
        List<SearchEntry> entries = new ArrayList<>(rows.size());

        for (NavigationRow row : rows) {
            String courseName = catalogNames.course(row.courseSlug(), row.courseName(), language);
            String categoryName = catalogNames.category(row.categorySlug(), row.categoryName(), language);
            entries.add(new SearchEntry(
                    row.topicSlug(),
                    row.title(),
                    SummaryFormatter.toPlainText(row.summary()),
                    courseName,
                    categoryName));
        }

        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic())
                .header("X-Robots-Tag", "noindex")
                .body(entries);
    }

    public record SearchEntry(String slug, String title, String summary, String course, String category) {
    }
}
