package com.cdurgun.learning.controller;

import com.cdurgun.learning.domain.Language;
import com.cdurgun.learning.domain.Topic;
import com.cdurgun.learning.domain.TopicTranslation;
import com.cdurgun.learning.repository.TopicRepository;
import com.cdurgun.learning.repository.TopicTranslationRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SearchControllerTest {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TopicRepository topicRepository;

    @Autowired
    private TopicTranslationRepository topicTranslationRepository;

    @Test
    void searchIndexReturnsPublishedLessonsInRequestedLanguageWithCacheAndNoindexHeaders() throws Exception {
        String enBody = mockMvc.perform(get("/en/api/search-index"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().string("Cache-Control", containsString("max-age=300")))
                .andExpect(header().string("X-Robots-Tag", "noindex"))
                .andReturn().getResponse().getContentAsString();

        JsonNode enArray = JSON_MAPPER.readTree(enBody);
        assertThat(enArray.isArray()).isTrue();
        assertThat(enArray.size()).isGreaterThan(10);

        JsonNode enumEntry = findBySlug(enArray, "enum");
        assertThat(enumEntry).isNotNull();
        assertThat(enumEntry.path("title").asString()).isNotBlank();
        assertThat(enumEntry.path("course").asString()).isEqualTo("Java");
        assertThat(enumEntry.path("category").asString()).isNotBlank();
        assertThat(enumEntry.path("summary").asString()).doesNotContain("<code>");

        String trBody = mockMvc.perform(get("/tr/api/search-index"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Robots-Tag", "noindex"))
                .andReturn().getResponse().getContentAsString();

        JsonNode trArray = JSON_MAPPER.readTree(trBody);
        assertThat(findBySlug(trArray, "enum")).isNotNull();
    }

    @Test
    @Transactional
    void searchIndexExcludesUnpublishedTranslationsAndStripsSummaryCodeBackticks() throws Exception {
        Topic enumTopic = topicRepository.findBySlug("enum").orElseThrow();
        TopicTranslation enTranslation = topicTranslationRepository
                .findByTopicIdAndLanguage(enumTopic.getId(), Language.EN)
                .orElseThrow();
        TopicTranslation trTranslation = topicTranslationRepository
                .findByTopicIdAndLanguage(enumTopic.getId(), Language.TR)
                .orElseThrow();

        enTranslation.setSummary("Type-safe `enum` constants for `Predicate<T>` checks.");
        topicTranslationRepository.saveAndFlush(enTranslation);

        trTranslation.setPublished(false);
        topicTranslationRepository.saveAndFlush(trTranslation);

        String enBody = mockMvc.perform(get("/en/api/search-index"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode enEnum = findBySlug(JSON_MAPPER.readTree(enBody), "enum");
        assertThat(enEnum).isNotNull();
        assertThat(enEnum.path("summary").asString())
                .isEqualTo("Type-safe enum constants for Predicate<T> checks.");

        String trBody = mockMvc.perform(get("/tr/api/search-index"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(findBySlug(JSON_MAPPER.readTree(trBody), "enum")).isNull();
    }

    @Test
    void unsupportedLanguageReturnsNotFound() throws Exception {
        mockMvc.perform(get("/de/api/search-index"))
                .andExpect(status().isNotFound());
    }

    private static JsonNode findBySlug(JsonNode array, String slug) {
        for (JsonNode node : array) {
            if (slug.equals(node.path("slug").asString())) {
                return node;
            }
        }
        return null;
    }
}
