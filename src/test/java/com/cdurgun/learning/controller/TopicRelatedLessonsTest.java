package com.cdurgun.learning.controller;

import com.cdurgun.learning.service.NavigationService;
import com.cdurgun.learning.web.nav.CourseNav;
import com.cdurgun.learning.web.nav.CourseNav.CategoryNav;
import com.cdurgun.learning.web.nav.CourseNav.TopicNavItem;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Ders sonundaki kategori içi "İlgili Dersler" bölümü:
 * <ul>
 *   <li>Aynı kategorideki diğer yayınlanmış derslerden en yakın en fazla 3 tanesini gösterir.</li>
 *   <li>Mevcut dersi ve Önceki/Sonraki butonlarında zaten gösterilen dersleri tekrarlamaz.</li>
 *   <li>Kategoride Önceki/Sonraki dışında başka ders kalmıyorsa bölüm hiç çizilmez.</li>
 *   <li>Kategori hub bağlantısını ({@code /{lang}/courses/{course}#{category}}) içerir ve sağdaki
 *       "Bu sayfada" TOC'unu ya da tek {@code <h1>} kuralını bozmaz.</li>
 * </ul>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TopicRelatedLessonsTest {

    @Autowired
    private MockMvc mockMvc;

    private static TopicNavItem item(String slug) {
        return new TopicNavItem(slug, "Title " + slug, "Summary of `" + slug + "`", "BEGINNER", 15);
    }

    private static List<CourseNav> sampleNav(String... slugs) {
        List<TopicNavItem> items = java.util.Arrays.stream(slugs).map(TopicRelatedLessonsTest::item).toList();
        return List.of(new CourseNav("Java", "java", List.of(new CategoryNav("Exceptions", "exceptions", items))));
    }

    @Test
    void selectsUpToThreeClosestTopicsInCategoryExcludingCurrentPreviousAndNext() {
        List<CourseNav> nav = sampleNav("t1", "t2", "t3", "t4", "t5", "t6", "t7");

        // t4 üzerindeyken: previous=t3, next=t5 hariç tutulur; en yakın 3 ders t2, t6, t7 olur ve
        // doğal kategori sırasında döner.
        List<TopicNavItem> related = NavigationService.selectRelatedInCategory(
                nav, "java", "exceptions", "t4", "t3", "t5", 3);

        assertThat(related).extracting(TopicNavItem::slug)
                .containsExactly("t2", "t6", "t7");
    }

    @Test
    void returnsEmptyWhenPrevAndNextAlreadyCoverAllSiblingsInSmallCategory() {
        List<CourseNav> nav = sampleNav("only-1", "only-2", "only-3");

        List<TopicNavItem> related = NavigationService.selectRelatedInCategory(
                nav, "java", "exceptions", "only-2", "only-1", "only-3", 3);

        assertThat(related).isEmpty();
    }

    @Test
    void firstTopicInCategoryPicksUpcomingTopicsAfterNext() {
        List<CourseNav> nav = sampleNav("t1", "t2", "t3", "t4", "t5");

        // t1 üzerindeyken previous başka kategoriden (prev-cat), next=t2; kalanlardan t3, t4, t5 seçilir.
        List<TopicNavItem> related = NavigationService.selectRelatedInCategory(
                nav, "java", "exceptions", "t1", "prev-cat", "t2", 3);

        assertThat(related).extracting(TopicNavItem::slug)
                .containsExactly("t3", "t4", "t5");
    }

    @Test
    void englishTopicPageRendersRelatedLessonsWithoutDuplicatingPrevOrNext() throws Exception {
        String html = mockMvc.perform(get("/en/topics/try-catch-finally"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        Document doc = Jsoup.parse(html);
        Element section = doc.selectFirst("section.related-topics");
        assertThat(section).isNotNull();
        assertThat(section.selectFirst("#related-topics-heading").text()).isEqualTo("More in Exceptions");

        Element viewAll = section.selectFirst("a[href='/en/courses/java#exceptions']");
        assertThat(viewAll).isNotNull();

        List<String> relatedHrefs = section.select("a.related-topic-link").eachAttr("href");
        assertThat(relatedHrefs).hasSizeBetween(1, 3);
        assertThat(relatedHrefs).doesNotContain("/en/topics/try-catch-finally");

        // Prev/Next butonlarındaki hedefler ilgili ders kartlarında tekrar edilmez.
        List<String> prevNextHrefs = doc.select("nav[aria-label='Konu navigasyonu'] a").eachAttr("href");
        assertThat(relatedHrefs).doesNotContainAnyElementsOf(prevNextHrefs);

        // Sağ TOC'a sızmaz ve tek <h1> kuralı korunur.
        assertThat(doc.select("nav.toc-sticky a[href='#related-topics-heading']")).isEmpty();
        assertThat(doc.select("h1")).hasSize(1);
    }

    @Test
    void turkishTopicPageRendersLocalizedHeadingAndTurkishLinks() throws Exception {
        String html = mockMvc.perform(get("/tr/topics/try-catch-finally"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        Document doc = Jsoup.parse(html);
        Element section = doc.selectFirst("section.related-topics");
        assertThat(section).isNotNull();
        assertThat(section.selectFirst("#related-topics-heading").text())
                .isEqualTo("Exception'lar Kategorisindeki Diğer Dersler");
        assertThat(section.selectFirst("a[href='/tr/courses/java#exceptions']")).isNotNull();
        assertThat(section.select("a.related-topic-link").eachAttr("href"))
                .isNotEmpty()
                .allMatch(href -> href.startsWith("/tr/topics/"));
    }
}
