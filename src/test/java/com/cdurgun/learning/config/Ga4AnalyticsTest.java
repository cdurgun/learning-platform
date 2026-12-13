package com.cdurgun.learning.config;

import com.cdurgun.learning.domain.Role;
import com.cdurgun.learning.domain.User;
import com.cdurgun.learning.repository.UserRepository;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Çerez onayı VE geçerli bir GA4 Measurement ID birlikte verildiğinde:
 * <ul>
 *   <li>Public sayfalarda banner yalnızca {@code data-ga4-id} taşır; ham HTML'e hiçbir
 *       {@code googletagmanager}/{@code gtag} script'i gömülmez (strict consent).</li>
 *   <li>Admin sayfalarında ({@code /{lang}/admin/**}) {@code data-ga4-id} üretilmez.</li>
 * </ul>
 */
@SpringBootTest(properties = {
        "app.analytics.consent-enabled=true",
        "app.analytics.ga4-measurement-id=G-TEST12345"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Ga4AnalyticsTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void publicPagesExposeGa4IdOnlyOnConsentBannerWithoutEmbeddingGtagScript() throws Exception {
        for (String path : new String[]{"/en", "/tr", "/en/topics/enum", "/en/courses/java", "/en/privacy", "/en/login"}) {
            String html = mockMvc.perform(get(path))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();

            assertThat(html).as(path).contains("data-ga4-id=\"G-TEST12345\"");
            assertThat(html.toLowerCase()).as(path)
                    .doesNotContain("googletagmanager", "google-analytics", "gtag(", "adsbygoogle");
        }
    }

    @Test
    void adminPagesDoNotExposeGa4Id() throws Exception {
        String email = "ga4-admin-" + UUID.randomUUID() + "@example.com";
        String password = "correct-password";
        userRepository.save(User.builder()
                .email(email)
                .passwordHash(passwordEncoder.encode(password))
                .displayName("GA4 Admin")
                .role(Role.ADMIN)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build());

        MvcResult login = mockMvc.perform(post("/en/login")
                        .param("username", email)
                        .param("password", password)
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        HttpSession session = login.getRequest().getSession(false);

        for (String path : new String[]{"/en/admin/questions", "/tr/admin/questions"}) {
            String html = mockMvc.perform(get(path).session((MockHttpSession) session))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            assertThat(html).as(path).doesNotContain("data-ga4-id");
        }
    }
}
