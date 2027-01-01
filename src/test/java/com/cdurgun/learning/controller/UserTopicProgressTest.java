package com.cdurgun.learning.controller;

import com.cdurgun.learning.web.nav.CourseNav;
import com.cdurgun.learning.web.nav.CourseNav.CategoryNav;
import com.cdurgun.learning.web.nav.CourseNav.TopicNavItem;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UserTopicProgressTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void courseNavProgressMathRespectsBoundariesAndPublishedScope() {
        List<TopicNavItem> items = new ArrayList<>();
        for (int i = 1; i <= 250; i++) {
            items.add(new TopicNavItem("t-" + i, "Topic " + i, "Summary", "BEGINNER", 10));
        }
        CourseNav course = new CourseNav("Java", "java", List.of(new CategoryNav("Basics", "basics", items)));

        assertThat(course.completedCount(Set.of())).isZero();
        assertThat(course.completionPercent(Set.of())).isZero();

        // Başka kurstaki ya da bu dilde yayında olmayan dersler paya dahil edilmez.
        assertThat(course.completedCount(Set.of("other-course-topic", "draft-topic"))).isZero();
        assertThat(course.completionPercent(Set.of("other-course-topic"))).isZero();

        // 1 / 250 (%0.4) -> en az 1 ders tamamlandığı için 0%'a düşmez, 1% gösterilir.
        assertThat(course.completedCount(Set.of("t-1"))).isEqualTo(1);
        assertThat(course.completionPercent(Set.of("t-1"))).isEqualTo(1);

        // 249 / 250 (%99.6) -> tüm dersler bitmeden 100%'e yuvarlanmaz, 99% gösterilir.
        Set<String> almostAll = new HashSet<>();
        for (int i = 1; i <= 249; i++) {
            almostAll.add("t-" + i);
        }
        assertThat(course.completedCount(almostAll)).isEqualTo(249);
        assertThat(course.completionPercent(almostAll)).isEqualTo(99);

        // 250 / 250 -> tam %100.
        almostAll.add("t-250");
        assertThat(course.completedCount(almostAll)).isEqualTo(250);
        assertThat(course.completionPercent(almostAll)).isEqualTo(100);
    }

    @Test
    void anonymousVisitorSeesSignInPromptOnlyOnTopicPageAndCannotMutateProgress() throws Exception {
        mockMvc.perform(get("/en/topics/enum"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("topic-progress-anon")))
                .andExpect(content().string(containsString("Sign in to save and track your lesson progress.")))
                .andExpect(content().string(not(containsString("data-topic-progress-form"))))
                .andExpect(content().string(not(containsString("/js/topic-progress-"))))
                .andExpect(content().string(not(containsString("topic-progress.js"))));

        mockMvc.perform(get("/en/courses/java"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("data-course-progress"))))
                .andExpect(content().string(not(containsString("topic-card-check"))));

        mockMvc.perform(get("/en"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("data-course-progress"))))
                .andExpect(content().string(not(containsString("data-sidebar-check"))));

        // JSON fetch isteği 401 alır (sessiz login HTML yönlendirmesi olmaz).
        mockMvc.perform(post("/en/topics/enum/progress")
                        .param("completed", "true")
                        .accept(MediaType.APPLICATION_JSON)
                        .with(csrf()))
                .andExpect(status().isUnauthorized());

        // Standart HTML form POST ise login sayfasına yönlenir.
        mockMvc.perform(post("/en/topics/enum/progress")
                        .param("completed", "true")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/en/login"));
    }

    @Test
    void authenticatedUserCanToggleProgressAcrossLanguagesWithCsrfProtection() throws Exception {
        MockHttpSession session = registerAndLogin();

        // CSRF olmadan 403 reddedilir.
        mockMvc.perform(post("/en/topics/enum/progress")
                        .session(session)
                        .param("completed", "true")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());

        // Başlangıçta ders tamamlanmamış görünür ve hashed topic-progress.js yüklenir.
        String initialEnHtml = mockMvc.perform(get("/en/topics/enum").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-topic-progress-form")))
                .andExpect(content().string(containsString("Mark as completed")))
                .andExpect(content().string(not(containsString("topic-progress-anon"))))
                .andReturn().getResponse().getContentAsString();
        assertThat(initialEnHtml).containsPattern("/js/topic-progress-[0-9a-f]{32}\\.js");

        // JSON fetch ile tamamlandı işaretle (ve çift tıklama idempotency'sini doğrula).
        for (int attempt = 0; attempt < 2; attempt++) {
            mockMvc.perform(post("/en/topics/enum/progress")
                            .session(session)
                            .param("completed", "true")
                            .accept(MediaType.APPLICATION_JSON)
                            .with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.topicSlug").value("enum"))
                    .andExpect(jsonPath("$.completed").value(true));
        }

        // EN'de tamamlanan ders TR sayfasında da tamamlanmış görünür (dilden bağımsız ilerleme).
        String completedTrHtml = mockMvc.perform(get("/tr/topics/enum").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Bu dersi tamamladın.")))
                .andExpect(content().string(containsString("aria-pressed=\"true\"")))
                .andReturn().getResponse().getContentAsString();
        assertThat(completedTrHtml).containsPattern(
                "data-sidebar-topic=\"enum\"[^>]*>\\s*<span>[^<]+</span>\\s*<span class=\"topic-complete-check\"\\s+data-sidebar-check(?![^>]*hidden)");

        // Kurs sayfasında ve anasayfada ilerleme çubuğu + kart rozeti görünür.
        mockMvc.perform(get("/tr/courses/java").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-course-progress")))
                .andExpect(content().string(containsString("1 / ")))
                .andExpect(content().string(containsString("ders tamamlandı")))
                .andExpect(content().string(containsString("topic-card-check")));

        mockMvc.perform(get("/en").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-course-progress")))
                .andExpect(content().string(containsString("1 / ")))
                .andExpect(content().string(containsString("lessons completed")));

        // JS kapalı form POST fallback'i: 303 See Other ile ders sayfasına döner ve işareti kaldırır.
        mockMvc.perform(post("/tr/topics/enum/progress")
                        .session(session)
                        .param("completed", "false")
                        .with(csrf()))
                .andExpect(status().isSeeOther())
                .andExpect(header().string("Location", "/tr/topics/enum"));

        mockMvc.perform(get("/en/topics/enum").session(session))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Finished this lesson?")))
                .andExpect(content().string(containsString("aria-pressed=\"false\"")));

        // Var olmayan konu -> 404.
        mockMvc.perform(post("/en/topics/does-not-exist-xyz/progress")
                        .session(session)
                        .param("completed", "true")
                        .accept(MediaType.APPLICATION_JSON)
                        .with(csrf()))
                .andExpect(status().isNotFound());
    }

    private MockHttpSession registerAndLogin() throws Exception {
        String email = "progress-" + UUID.randomUUID() + "@example.com";
        mockMvc.perform(post("/en/register")
                        .param("email", email)
                        .param("password", "correct-password")
                        .param("displayName", "Progress Tester")
                        .param("termsAccepted", "true")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection());

        MvcResult loginResult = mockMvc.perform(post("/en/login")
                        .param("username", email)
                        .param("password", "correct-password")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andReturn();

        HttpSession session = loginResult.getRequest().getSession(false);
        assertThat(session).isNotNull();
        return (MockHttpSession) session;
    }
}
