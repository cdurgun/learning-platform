package com.cdurgun.learning.controller;

import com.cdurgun.learning.domain.Language;
import com.cdurgun.learning.service.UserTopicProgressService;
import com.cdurgun.learning.web.progress.TopicProgressResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.net.URI;

/**
 * Giriş yapmış kullanıcının bir dersi "tamamlandı / tamamlanmadı" olarak işaretlemesi.
 *
 * <p>Aynı uç nokta hem progressive-enhancement {@code fetch()} isteğini ({@code Accept:
 * application/json} -> 200 JSON) hem de JavaScript kapalıyken standart HTML form gönderimini
 * (303 See Other -> ders sayfası) destekler. Yetkilendirme ve CSRF koruması
 * {@code SecurityConfig} tarafından zorunlu tutulur.</p>
 */
@Controller
public class TopicProgressController {

    private final UserTopicProgressService progressService;

    public TopicProgressController(UserTopicProgressService progressService) {
        this.progressService = progressService;
    }

    @PostMapping("/{lang:en|tr}/topics/{slug}/progress")
    public ResponseEntity<?> updateProgress(@PathVariable String lang,
                                            @PathVariable String slug,
                                            @RequestParam boolean completed,
                                            Authentication authentication,
                                            HttpServletRequest request) {
        Language language = Language.fromCode(lang);
        String email = authentication != null ? authentication.getName() : null;
        boolean currentState = progressService.setCompleted(email, slug, language, completed);

        if (wantsJson(request)) {
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new TopicProgressResponse(slug, currentState));
        }

        return ResponseEntity.status(HttpStatus.SEE_OTHER)
                .location(URI.create("/" + language.getCode() + "/topics/" + slug))
                .build();
    }

    private static boolean wantsJson(HttpServletRequest request) {
        String accept = request.getHeader(HttpHeaders.ACCEPT);
        return accept != null && accept.contains(MediaType.APPLICATION_JSON_VALUE);
    }
}
