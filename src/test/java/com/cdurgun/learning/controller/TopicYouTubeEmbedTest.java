package com.cdurgun.learning.controller;

import com.cdurgun.learning.domain.Language;
import com.cdurgun.learning.domain.Topic;
import com.cdurgun.learning.domain.TopicTranslation;
import com.cdurgun.learning.repository.TopicRepository;
import com.cdurgun.learning.repository.TopicTranslationRepository;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Ders sayfalarındaki lite YouTube facade ve {@code VideoObject} JSON-LD doğrulaması.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TopicYouTubeEmbedTest {

    private static final String TEST_VIDEO_ID = "dQw4w9WgXcQ";
    private static final Pattern YOUTUBE_SCRIPT =
            Pattern.compile("<script defer(?:=\"defer\")? src=\"(/js/youtube-embed-[0-9a-f]{32}\\.js)\"></script>");
    private static final Pattern JSON_LD_BLOCK =
            Pattern.compile("<script type=\"application/ld\\+json\">(.*?)</script>", Pattern.DOTALL);

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private TopicRepository topicRepository;
    @Autowired
    private TopicTranslationRepository topicTranslationRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void normalizeYoutubeVideoIdAcceptsOnlyValidElevenCharIds() {
        assertThat(TopicController.normalizeYoutubeVideoId("dQw4w9WgXcQ")).isEqualTo("dQw4w9WgXcQ");
        assertThat(TopicController.normalizeYoutubeVideoId("  a_B-1234567  ")).isEqualTo("a_B-1234567");
        assertThat(TopicController.normalizeYoutubeVideoId(null)).isNull();
        assertThat(TopicController.normalizeYoutubeVideoId("")).isNull();
        assertThat(TopicController.normalizeYoutubeVideoId("short")).isNull();
        assertThat(TopicController.normalizeYoutubeVideoId("toolong12345")).isNull();
        assertThat(TopicController.normalizeYoutubeVideoId("bad\"id<1234")).isNull();
    }

    @Test
    void topicWithoutVideoRendersNoFacadeScriptOrVideoJsonLd() throws Exception {
        for (String path : new String[]{"/en/topics/enum", "/tr/topics/enum"}) {
            String html = mockMvc.perform(get(path))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            assertThat(html).as(path).doesNotContain(
                    "yt-facade", "youtube-embed", "VideoObject", "i.ytimg.com", "<iframe");
        }
    }

    @Test
    void topicWithVideoIdOnlyRendersLiteFacadeWithoutIframeOrVideoObject() throws Exception {
        TopicTranslation en = findTranslation("enum", Language.EN);
        TopicTranslation tr = findTranslation("enum", Language.TR);
        String origEnId = en.getYoutubeVideoId();
        LocalDate origEnDate = en.getYoutubeUploadDate();
        String origTrId = tr.getYoutubeVideoId();
        LocalDate origTrDate = tr.getYoutubeUploadDate();

        try {
            en.setYoutubeVideoId(TEST_VIDEO_ID);
            en.setYoutubeUploadDate(null);
            topicTranslationRepository.saveAndFlush(en);

            tr.setYoutubeVideoId(TEST_VIDEO_ID);
            tr.setYoutubeUploadDate(null);
            topicTranslationRepository.saveAndFlush(tr);

            String enHtml = mockMvc.perform(get("/en/topics/enum"))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            assertThat(enHtml).contains(
                    "class=\"yt-facade\"",
                    "data-video-id=\"" + TEST_VIDEO_ID + "\"",
                    "https://i.ytimg.com/vi/" + TEST_VIDEO_ID + "/hqdefault.jpg",
                    "loading=\"lazy\"",
                    "https://www.youtube.com/watch?v=" + TEST_VIDEO_ID,
                    ">Video Lesson<",
                    ">Watch on YouTube<");
            assertThat(enHtml).doesNotContain("<iframe", "VideoObject", "??video.");

            Matcher script = YOUTUBE_SCRIPT.matcher(enHtml);
            assertThat(script.find()).as("loads youtube-embed.js deferred with content hash").isTrue();
            String js = mockMvc.perform(get(script.group(1)))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            assertThat(js).contains("youtube-nocookie.com/embed/");

            String trHtml = mockMvc.perform(get("/tr/topics/enum"))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            assertThat(trHtml).contains(">Video Ders<", ">YouTube&#39;da izle<")
                    .doesNotContain("<iframe", "VideoObject", "??video.");
        } finally {
            en.setYoutubeVideoId(origEnId);
            en.setYoutubeUploadDate(origEnDate);
            topicTranslationRepository.saveAndFlush(en);
            tr.setYoutubeVideoId(origTrId);
            tr.setYoutubeUploadDate(origTrDate);
            topicTranslationRepository.saveAndFlush(tr);
        }
    }

    @Test
    void topicWithVideoIdAndUploadDateRendersValidVideoObjectJsonLdAndKeepsPdfWorking() throws Exception {
        TopicTranslation en = findTranslation("enum", Language.EN);
        String origId = en.getYoutubeVideoId();
        LocalDate origDate = en.getYoutubeUploadDate();

        try {
            en.setYoutubeVideoId(TEST_VIDEO_ID);
            en.setYoutubeUploadDate(LocalDate.of(2026, 12, 20));
            topicTranslationRepository.saveAndFlush(en);

            String html = mockMvc.perform(get("/en/topics/enum"))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            JsonNode videoNode = findJsonLdByType(html, "VideoObject");
            assertThat(videoNode).as("VideoObject JSON-LD present and valid JSON").isNotNull();
            assertThat(videoNode.get("uploadDate").asString()).isEqualTo("2026-12-20");
            assertThat(videoNode.get("contentUrl").asString())
                    .isEqualTo("https://www.youtube.com/watch?v=" + TEST_VIDEO_ID);
            assertThat(videoNode.get("embedUrl").asString())
                    .isEqualTo("https://www.youtube-nocookie.com/embed/" + TEST_VIDEO_ID);
            assertThat(videoNode.get("thumbnailUrl").get(0).asString())
                    .isEqualTo("https://i.ytimg.com/vi/" + TEST_VIDEO_ID + "/hqdefault.jpg");
            assertThat(videoNode.get("inLanguage").asString()).isEqualTo("en");

            mockMvc.perform(get("/en/topics/enum/pdf"))
                    .andExpect(status().isOk());
        } finally {
            en.setYoutubeVideoId(origId);
            en.setYoutubeUploadDate(origDate);
            topicTranslationRepository.saveAndFlush(en);
        }
    }

    @Test
    void databaseConstraintsRejectInvalidVideoIdAndOrphanUploadDate() {
        TopicTranslation en = findTranslation("enum", Language.EN);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE topic_translation SET youtube_video_id = ? WHERE id = ?",
                "invalid-id", en.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE topic_translation SET youtube_video_id = NULL, youtube_upload_date = ? WHERE id = ?",
                LocalDate.of(2026, 12, 20), en.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private TopicTranslation findTranslation(String slug, Language language) {
        Topic topic = topicRepository.findBySlug(slug).orElseThrow();
        return topicTranslationRepository.findByTopicIdAndLanguage(topic.getId(), language).orElseThrow();
    }

    private JsonNode findJsonLdByType(String html, String expectedType) throws Exception {
        Matcher matcher = JSON_LD_BLOCK.matcher(html);
        while (matcher.find()) {
            JsonNode node = JSON.readTree(matcher.group(1));
            if (expectedType.equals(node.path("@type").asString())) {
                return node;
            }
        }
        return null;
    }
}
