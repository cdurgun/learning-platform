package com.cdurgun.learning.web.nav;

import com.cdurgun.learning.web.SummaryFormatter;

import java.util.List;
import java.util.Set;

/**
 * Sidebar/anasayfa için salt-okunur navigasyon ağacı. Entity'lerin doğrudan template'e
 * sızmasını önler ve yalnızca yayınlanmış (published) çevirileri içerir.
 */
public record CourseNav(String name, String slug, List<CategoryNav> categories) {

    /** Bu dilde yayında olan toplam ders sayısı (anasayfanın mobil kurs kartı için). */
    public int topicCount() {
        return categories.stream().mapToInt(category -> category.topics().size()).sum();
    }

    /** Bu dilde yayında olan derslerden kaçının girişli kullanıcı tarafından tamamlandığı. */
    public int completedCount(Set<String> completedSlugs) {
        if (completedSlugs == null || completedSlugs.isEmpty()) {
            return 0;
        }
        return categories.stream().mapToInt(category -> category.completedCount(completedSlugs)).sum();
    }

    /**
     * 0..100 arası tamamlama yüzdesi. En az 1 ders tamamlandıysa 0%'a yuvarlanmaz (en az 1%),
     * tüm dersler bitmeden de 100%'e yuvarlanmaz (en fazla 99%).
     */
    public int completionPercent(Set<String> completedSlugs) {
        int total = topicCount();
        if (total <= 0) {
            return 0;
        }
        int completed = completedCount(completedSlugs);
        if (completed <= 0) {
            return 0;
        }
        if (completed >= total) {
            return 100;
        }
        return Math.min(99, Math.max(1, (int) Math.round((completed * 100.0) / total)));
    }

    public record CategoryNav(String name, String slug, List<TopicNavItem> topics) {

        public int completedCount(Set<String> completedSlugs) {
            if (completedSlugs == null || completedSlugs.isEmpty()) {
                return 0;
            }
            int count = 0;
            for (TopicNavItem topic : topics) {
                if (completedSlugs.contains(topic.slug())) {
                    count++;
                }
            }
            return count;
        }
    }

    public record TopicNavItem(String slug, String title, String summary, String difficulty, Integer estimatedMinutes) {

        /** Kart özetinin {@code th:utext} ile basılacak güvenli HTML'i -- bkz. {@link SummaryFormatter}. */
        public String summaryHtml() {
            return SummaryFormatter.toHtml(summary);
        }

        /** Bağlantı sarılı kartlarda (stretched-link) iç içe {@code <a>} üretmeyen düz özet metni. */
        public String summaryPlainText() {
            return SummaryFormatter.toPlainText(summary);
        }
    }
}
