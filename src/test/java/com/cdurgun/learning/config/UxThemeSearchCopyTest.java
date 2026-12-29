package com.cdurgun.learning.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UxThemeSearchCopyTest {

    private static final Pattern THEME_JS = Pattern.compile("src=\"(/js/theme-[0-9a-f]{32}\\.js)\"");
    private static final Pattern SEARCH_JS = Pattern.compile("src=\"(/js/search-[0-9a-f]{32}\\.js)\"");
    private static final Pattern CODE_COPY_JS = Pattern.compile("src=\"(/js/code-copy-[0-9a-f]{32}\\.js)\"");

    @Autowired
    private MockMvc mockMvc;

    @Test
    void pagesIncludeFoucSafeThemeInitializerBeforeBootstrapAndHashedUiScripts() throws Exception {
        for (String path : new String[]{"/en", "/tr", "/en/courses/java", "/en/topics/enum", "/en/about", "/en/quiz", "/en/login", "/en/register"}) {
            String html = mockMvc.perform(get(path))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            int themeInitIdx = html.indexOf("localStorage.getItem('lfx_theme')==='dark'");
            int bootstrapCssIdx = html.indexOf("/css/bootstrap");
            assertThat(themeInitIdx).as("themeInit present on " + path).isGreaterThan(0);
            assertThat(themeInitIdx).as("themeInit runs before bootstrap.min.css on " + path).isLessThan(bootstrapCssIdx);

            assertThat(html).as(path).contains("id=\"searchModal\"");
            assertThat(html).as(path).contains("data-theme-toggle");
            assertThat(html).as(path).contains("data-search-open");
        }

        String enHome = mockMvc.perform(get("/en")).andReturn().getResponse().getContentAsString();
        assertThat(enHome).contains("data-search-index-url=\"/en/api/search-index\"");

        String trHome = mockMvc.perform(get("/tr")).andReturn().getResponse().getContentAsString();
        assertThat(trHome).contains("data-search-index-url=\"/tr/api/search-index\"");

        Matcher themeJs = THEME_JS.matcher(enHome);
        assertThat(themeJs.find()).isTrue();
        mockMvc.perform(get(themeJs.group(1))).andExpect(status().isOk());

        Matcher searchJs = SEARCH_JS.matcher(enHome);
        assertThat(searchJs.find()).isTrue();
        mockMvc.perform(get(searchJs.group(1))).andExpect(status().isOk());
    }

    @Test
    void lessonPagesRenderLocalizedCodeCopyAttributesAndScriptWhilePdfRemainsLight() throws Exception {
        String enTopic = mockMvc.perform(get("/en/topics/enum"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(enTopic)
                .contains("data-copy-label=\"Copy\"")
                .contains("data-copied-label=\"Copied\"");

        Matcher copyJs = CODE_COPY_JS.matcher(enTopic);
        assertThat(copyJs.find()).isTrue();
        mockMvc.perform(get(copyJs.group(1))).andExpect(status().isOk());

        String trTopic = mockMvc.perform(get("/tr/topics/enum"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(trTopic)
                .contains("data-copy-label=\"Kopyala\"")
                .contains("data-copied-label=\"Kopyalandı\"");

        mockMvc.perform(get("/en/topics/enum/pdf"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF));
    }
}
