package com.cdurgun.learning.controller;

import com.cdurgun.learning.domain.Language;
import com.cdurgun.learning.domain.Topic;
import com.cdurgun.learning.domain.TopicTranslation;
import com.cdurgun.learning.domain.TopicVideo;
import com.cdurgun.learning.repository.TopicRepository;
import com.cdurgun.learning.repository.TopicTranslationRepository;
import com.cdurgun.learning.repository.TopicVideoRepository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Ders sayfalarındaki lite YouTube facade, çoklu video bölüm seçici, Türkçe altyazı desteği ve
 * {@code VideoObject} JSON-LD doğrulaması.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TopicYouTubeEmbedTest {

    private static final Pattern YOUTUBE_SCRIPT =
            Pattern.compile("<script defer(?:=\"defer\")? src=\"(/js/youtube-embed-[0-9a-f]{32}\\.js)\"></script>");
    private static final Pattern JSON_LD_BLOCK =
            Pattern.compile("<script type=\"application/ld\\+json\">(.*?)</script>", Pattern.DOTALL);

    private static final Set<String> SEEDED_VIDEO_SLUGS = Set.of(
            "enum",
            "optional",
            "records",
            "lambda-expressions",
            "built-in-functional-interfaces",
            "stream-fundamentals",
            "collectors",
            "primitive-parallel-streams",
            "introduction-to-generics",
            "generic-methods",
            "bounded-type-parameters",
            "wildcards",
            "generics-with-collections",
            "type-erasure-and-generic-limitations",
            "introduction-to-exceptions",
            "try-catch-finally",
            "exception-hierarchy",
            "checked-vs-unchecked-exceptions",
            "throw-and-throws",
            "custom-exceptions",
            "wrapper-classes",
            "dependency-injection"
    );

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TopicRepository topicRepository;
    @Autowired
    private TopicTranslationRepository topicTranslationRepository;
    @Autowired
    private TopicVideoRepository topicVideoRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void normalizeYoutubeVideoIdAndFullTitleHelpersHandleEdgeCases() {
        assertThat(TopicController.normalizeYoutubeVideoId("dQw4w9WgXcQ")).isEqualTo("dQw4w9WgXcQ");
        assertThat(TopicController.normalizeYoutubeVideoId(" -VnvjIQDu7Y ")).isEqualTo("-VnvjIQDu7Y");
        assertThat(TopicController.normalizeYoutubeVideoId(null)).isNull();
        assertThat(TopicController.normalizeYoutubeVideoId("")).isNull();
        assertThat(TopicController.normalizeYoutubeVideoId("short")).isNull();
        assertThat(TopicController.normalizeYoutubeVideoId("toolong12345")).isNull();
        assertThat(TopicController.normalizeYoutubeVideoId("bad\"id<1234")).isNull();

        assertThat(TopicController.buildVideoFullTitle("Generic Methods", "Generic Methods"))
                .isEqualTo("Generic Methods");
        assertThat(TopicController.buildVideoFullTitle("Enum", "Enums Explained"))
                .isEqualTo("Enum — Enums Explained");
    }

    @Test
    void topicWithoutVideoRendersNoFacadeScriptOrVideoJsonLd() throws Exception {
        for (String path : new String[]{"/en/topics/string", "/tr/topics/string"}) {
            String html = mockMvc.perform(get(path))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            assertThat(html).as(path).doesNotContain(
                    "yt-facade", "youtube-embed", "VideoObject", "i.ytimg.com", "<iframe", "lesson-video-parts");
        }
    }

    @Test
    void singleVideoSeededTopicRendersLiteFacadeSubtitleBadgeOnTrAndAccurateJsonLd() throws Exception {
        String enHtml = mockMvc.perform(get("/en/topics/generic-methods"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(enHtml).contains(
                "class=\"yt-facade\"",
                "data-page-lang=\"en\"",
                "data-video-id=\"PTAfOX3B0ig\"",
                "https://i.ytimg.com/vi/PTAfOX3B0ig/hqdefault.jpg",
                "loading=\"lazy\"",
                "https://www.youtube.com/watch?v=PTAfOX3B0ig",
                ">Video Lesson<",
                ">Watch on YouTube<");
        assertThat(enHtml).doesNotContain("<iframe", "lesson-video-parts", "lesson-video-badge", "??video.");

        List<JsonNode> enVideos = findJsonLdNodesByType(enHtml, "VideoObject");
        assertThat(enVideos).hasSize(1);
        JsonNode enVideo = enVideos.get(0);
        assertThat(enVideo.get("name").asString()).isEqualTo("Generic Methods");
        assertThat(enVideo.get("uploadDate").asString()).isEqualTo("2026-10-24");
        assertThat(enVideo.get("contentUrl").asString()).isEqualTo("https://www.youtube.com/watch?v=PTAfOX3B0ig");
        assertThat(enVideo.get("embedUrl").asString()).isEqualTo("https://www.youtube-nocookie.com/embed/PTAfOX3B0ig");
        assertThat(enVideo.get("inLanguage").asString()).isEqualTo("en");

        String trHtml = mockMvc.perform(get("/tr/topics/generic-methods"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(trHtml).contains(
                ">Video Ders<",
                "class=\"lesson-video-badge\"",
                "Türkçe altyazılı",
                "data-page-lang=\"tr\"",
                "data-audio-lang=\"en\"",
                ">YouTube&#39;da izle<");
        assertThat(trHtml).doesNotContain("<iframe", "lesson-video-parts", "??video.");

        List<JsonNode> trVideos = findJsonLdNodesByType(trHtml, "VideoObject");
        assertThat(trVideos).hasSize(1);
        // Türkçe sayfada bile videonun konuşma dili İngilizce olduğu için JSON-LD inLanguage = "en" kalır.
        assertThat(trVideos.get(0).get("inLanguage").asString()).isEqualTo("en");

        mockMvc.perform(get("/en/topics/generic-methods/pdf"))
                .andExpect(status().isOk());
    }

    @Test
    void multiVideoSeededTopicRendersChapterSelectorAndAllVideoObjects() throws Exception {
        String html = mockMvc.perform(get("/en/topics/enum"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(html).contains(
                "class=\"lesson-video-parts mb-2\"",
                "role=\"tablist\"",
                "1. Enums Explained",
                "2. Enum Methods",
                "3. EnumSet, EnumMap",
                "data-video-id=\"6Cn-nSf7kR0\"",
                "data-video-id=\"CE1xk_Xs6n0\"",
                "data-video-id=\"qiDB13sVoRI\"");
        assertThat(html).doesNotContain("<iframe", "??video.");

        Matcher script = YOUTUBE_SCRIPT.matcher(html);
        assertThat(script.find()).as("loads youtube-embed.js deferred with content hash").isTrue();
        String js = mockMvc.perform(get(script.group(1)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(js).contains("youtube-nocookie.com/embed/", "cc_load_policy=1", "selectVideoPart");

        List<JsonNode> videoNodes = findJsonLdNodesByType(html, "VideoObject");
        assertThat(videoNodes).hasSize(3);
        assertThat(videoNodes).extracting(n -> n.get("contentUrl").asString()).containsExactly(
                "https://www.youtube.com/watch?v=6Cn-nSf7kR0",
                "https://www.youtube.com/watch?v=CE1xk_Xs6n0",
                "https://www.youtube.com/watch?v=qiDB13sVoRI");
        assertThat(videoNodes).allSatisfy(n -> {
            assertThat(n.get("uploadDate").asString()).isEqualTo("2026-10-12");
            assertThat(n.get("inLanguage").asString()).isEqualTo("en");
        });

        String recordsHtml = mockMvc.perform(get("/en/topics/records"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(findJsonLdNodesByType(recordsHtml, "VideoObject")).hasSize(4);

        // Tire (-) ile başlayan video ID (-VnvjIQDu7Y, try-catch-finally) sorunsuz işlenir.
        String tryCatchHtml = mockMvc.perform(get("/en/topics/try-catch-finally"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(tryCatchHtml).contains("data-video-id=\"-VnvjIQDu7Y\"");

        mockMvc.perform(get("/en/topics/enum/pdf"))
                .andExpect(status().isOk());
    }

    @Test
    void allThirtyThreeChannelVideosAreSeededAndUpdatedAtDatesAdvanced() {
        Integer seededCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM topic_video", Integer.class);
        assertThat(seededCount).isEqualTo(33);

        Integer distinctTopics = jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT topic_id) FROM topic_video", Integer.class);
        assertThat(distinctTopics).isEqualTo(22);

        for (String slug : SEEDED_VIDEO_SLUGS) {
            Topic topic = topicRepository.findBySlug(slug).orElseThrow();
            for (Language lang : new Language[]{Language.EN, Language.TR}) {
                TopicTranslation tt = topicTranslationRepository
                        .findByTopicIdAndLanguage(topic.getId(), lang)
                        .orElseThrow();
                assertThat(tt.getUpdatedAt())
                        .as(slug + " (" + lang.getCode() + ") updated_at")
                        .isAfterOrEqualTo(LocalDate.of(2026, 12, 29));
            }
        }
    }

    @Test
    void languageSpecificVideoOverridesSharedVideosOnlyOnThatLanguagePage() throws Exception {
        Topic enumTopic = topicRepository.findBySlug("enum").orElseThrow();
        TopicVideo trDedicated = TopicVideo.builder()
                .topic(enumTopic)
                .language(Language.TR)
                .position(1)
                .youtubeVideoId("dQw4w9WgXcQ")
                .title("Enum Türkçe Özel")
                .audioLanguage(Language.TR)
                .uploadDate(LocalDate.of(2026, 12, 20))
                .build();
        TopicVideo saved = topicVideoRepository.saveAndFlush(trDedicated);
        try {
            String trHtml = mockMvc.perform(get("/tr/topics/enum"))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            assertThat(trHtml).contains("data-video-id=\"dQw4w9WgXcQ\"")
                    .doesNotContain("lesson-video-parts", "lesson-video-badge");
            List<JsonNode> trVideos = findJsonLdNodesByType(trHtml, "VideoObject");
            assertThat(trVideos).hasSize(1);
            assertThat(trVideos.get(0).get("inLanguage").asString()).isEqualTo("tr");

            String enHtml = mockMvc.perform(get("/en/topics/enum"))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            assertThat(findJsonLdNodesByType(enHtml, "VideoObject")).hasSize(3);
        } finally {
            topicVideoRepository.deleteById(saved.getId());
            topicVideoRepository.flush();
        }
    }

    @Test
    void databaseConstraintsRejectInvalidVideoIdPositionAndAudioLanguage() {
        Topic stringTopic = topicRepository.findBySlug("string").orElseThrow();

        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO topic_video (topic_id, position, youtube_video_id, title, audio_language, upload_date) "
                        + "VALUES (?, 1, 'bad-id', 'Bad', 'en', DATE '2026-10-12')",
                stringTopic.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO topic_video (topic_id, position, youtube_video_id, title, audio_language, upload_date) "
                        + "VALUES (?, 0, 'dQw4w9WgXcQ', 'ZeroPos', 'en', DATE '2026-10-12')",
                stringTopic.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "INSERT INTO topic_video (topic_id, position, youtube_video_id, title, audio_language, upload_date) "
                        + "VALUES (?, 1, 'dQw4w9WgXcQ', 'BadAudio', 'de', DATE '2026-10-12')",
                stringTopic.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private List<JsonNode> findJsonLdNodesByType(String html, String expectedType) throws Exception {
        List<JsonNode> matches = new ArrayList<>();
        Matcher matcher = JSON_LD_BLOCK.matcher(html);
        while (matcher.find()) {
            JsonNode node = JSON.readTree(matcher.group(1));
            if (expectedType.equals(node.path("@type").asString())) {
                matches.add(node);
            }
        }
        return matches;
    }
}
