package com.cdurgun.learning.service;

import com.cdurgun.learning.domain.Category;
import com.cdurgun.learning.domain.Course;
import com.cdurgun.learning.domain.Difficulty;
import com.cdurgun.learning.domain.Language;
import com.cdurgun.learning.domain.Topic;
import com.cdurgun.learning.domain.TopicTranslation;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotation;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.text.PDFTextStripper;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.core.io.DefaultResourceLoader;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ders içeriğindeki GFM tablolarının ({@code TablesExtension}) web HTML'ine ve indirilebilir
 * PDF'e ({@link PdfExportService}) dönüşümü.
 */
class MarkdownTableRenderTest {

    private final MarkdownService markdownService =
            new MarkdownService(new CodeExampleResolver(new DefaultResourceLoader()));

    private Document renderHtml(String markdown) {
        return Jsoup.parseBodyFragment(markdownService.render(markdown, "no-such-topic").html());
    }

    @Test
    void gfmTableRendersWithTheadTbodyInlineCodeAndInternalLinks() {
        Document doc = renderHtml("""
                ## Karşılaştırma

                | Yapı | Erişim | Bağlantı |
                |---|---|---|
                | `ArrayList<E>` | O(1) dizin | ["Lists"](/tr/topics/lists) |
                | `LinkedList<E>` | O(n) dizin | Çift yönlü düğüm |
                """);

        assertThat(doc.select("h2#karşılaştırma, h2[id]")).hasSize(1);
        assertThat(doc.select("table")).hasSize(1);
        assertThat(doc.select("table > thead > tr > th")).extracting(Element::text)
                .containsExactly("Yapı", "Erişim", "Bağlantı");
        assertThat(doc.select("table > tbody > tr")).hasSize(2);
        assertThat(doc.select("tbody td > code")).extracting(Element::text)
                .containsExactly("ArrayList<E>", "LinkedList<E>");
        Element link = doc.selectFirst("tbody td > a");
        assertThat(link).isNotNull();
        assertThat(link.attr("href")).isEqualTo("/tr/topics/lists");
        assertThat(link.text()).isEqualTo("\"Lists\"");
    }

    @Test
    void columnAlignmentsArePreservedInHtml() {
        Document doc = renderHtml("""
                | Sol | Orta | Sağ |
                |:---|:---:|---:|
                | a | b | 42 |
                """);

        Element centerTh = doc.select("thead th").get(1);
        Element rightTh = doc.select("thead th").get(2);
        Element centerTd = doc.select("tbody td").get(1);
        Element rightTd = doc.select("tbody td").get(2);

        assertThat(alignmentOf(centerTh)).isEqualTo("center");
        assertThat(alignmentOf(centerTd)).isEqualTo("center");
        assertThat(alignmentOf(rightTh)).isEqualTo("right");
        assertThat(alignmentOf(rightTd)).isEqualTo("right");
    }

    @Test
    void pipesInsideCodeBlocksAndInlineCodeDoNotStartATable() {
        Document doc = renderHtml("""
                Mantıksal veya `a || b` operatörüdür.

                ```java
                if (a || b) {
                    System.out.println("ok");
                }
                ```
                """);

        assertThat(doc.select("table")).isEmpty();
        assertThat(doc.select("p > code").text()).isEqualTo("a || b");
    }

    @Test
    void tableFollowedByTipCalloutAndHeadingKeepsTocAndAlertIntact() {
        MarkdownService.MarkdownRenderResult result = markdownService.render("""
                ## Özet Tablosu

                | Tür | Zorunlu yakalama |
                |---|---|
                | Checked | Evet (`throws` veya `catch`) |
                | Unchecked | Hayır |

                > 💡 Tip Detaylar için ["Checked ve Unchecked Exception'lar"](/tr/topics/checked-vs-unchecked-exceptions) dersine bakın.

                ## Sonraki Adım

                Devam metni.
                """, "no-such-topic");

        assertThat(result.toc()).extracting(MarkdownService.TocEntry::text)
                .containsExactly("Özet Tablosu", "Sonraki Adım");
        Document doc = Jsoup.parseBodyFragment(result.html());
        assertThat(doc.select("table")).hasSize(1);
        assertThat(doc.select("div.alert.alert-info")).hasSize(1);
        assertThat(doc.select("blockquote")).isEmpty();
    }

    @Test
    void pdfExportRendersGfmTableWithTurkishCharactersInlineCodeAndAbsoluteLinks() throws Exception {
        PdfExportService pdfExportService = buildPdfExportService("https://www.learnforgex.com");

        String html = markdownService.render("""
                ## Koleksiyon Karşılaştırması

                | Sınıf | Sıra Garantisi | İlgili Ders |
                |:---|:---:|---|
                | `HashMap<K, V>` | Yok | ["Maps"](/tr/topics/maps) |
                | `LinkedHashMap<K, V>` | Ekleme sırası (ğüşiöç ĞÜŞİÖÇ) | Sabit öngörülebilir sıra |
                """, "no-such-topic").html();

        Course course = Course.builder().slug("java").name("Java").sortOrder(1).build();
        Category category = Category.builder().course(course).slug("collections").name("Collections").sortOrder(1).build();
        Topic topic = Topic.builder()
                .category(category)
                .slug("maps-overview")
                .difficulty(Difficulty.INTERMEDIATE)
                .estimatedMinutes(20)
                .sortOrder(1)
                .build();
        TopicTranslation translation = TopicTranslation.builder()
                .topic(topic)
                .language(Language.TR)
                .title("Tablo PDF Testi")
                .summary("GFM tablo PDF testi.")
                .published(true)
                .publishedAt(LocalDate.of(2026, 10, 1))
                .updatedAt(LocalDate.of(2026, 12, 30))
                .build();

        byte[] pdfBytes = pdfExportService.renderTopicPdf(topic, translation, Language.TR, html);
        assertThat(pdfBytes).isNotEmpty();

        try (PDDocument pdf = Loader.loadPDF(pdfBytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            String text = stripper.getText(pdf).replaceAll("\\s+", " ");

            assertThat(text)
                    .contains("Koleksiyon Karşılaştırması")
                    .contains("Sınıf")
                    .contains("Sıra Garantisi")
                    .contains("HashMap<K, V>")
                    .contains("LinkedHashMap<K, V>")
                    .contains("ğüşiöç ĞÜŞİÖÇ");

            List<String> linkUris = extractLinkUris(pdf);
            assertThat(linkUris).contains("https://www.learnforgex.com/tr/topics/maps");
            assertThat(linkUris).noneMatch(uri -> uri.startsWith("/"));
        }
    }

    private static String alignmentOf(Element cell) {
        if (cell.hasAttr("align")) {
            return cell.attr("align").trim().toLowerCase();
        }
        String style = cell.attr("style");
        if (style.contains("center")) {
            return "center";
        }
        if (style.contains("right")) {
            return "right";
        }
        return "";
    }

    private static PdfExportService buildPdfExportService(String baseUrl) {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode(TemplateMode.HTML);
        resolver.setCharacterEncoding(StandardCharsets.UTF_8.name());

        SpringTemplateEngine templateEngine = new SpringTemplateEngine();
        templateEngine.setTemplateResolver(resolver);

        ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("messages");
        messageSource.setDefaultEncoding(StandardCharsets.UTF_8.name());

        return new PdfExportService(templateEngine, messageSource, baseUrl, new CatalogNames(messageSource));
    }

    private static List<String> extractLinkUris(PDDocument pdf) throws Exception {
        List<String> uris = new ArrayList<>();
        for (PDPage page : pdf.getPages()) {
            for (PDAnnotation annotation : page.getAnnotations()) {
                if (annotation instanceof PDAnnotationLink link
                        && link.getAction() instanceof PDActionURI uri) {
                    uris.add(uri.getURI());
                }
            }
        }
        return uris;
    }
}
