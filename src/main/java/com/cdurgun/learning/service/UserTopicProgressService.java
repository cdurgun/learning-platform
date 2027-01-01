package com.cdurgun.learning.service;

import com.cdurgun.learning.domain.Language;
import com.cdurgun.learning.domain.Topic;
import com.cdurgun.learning.domain.TopicTranslation;
import com.cdurgun.learning.domain.User;
import com.cdurgun.learning.repository.TopicRepository;
import com.cdurgun.learning.repository.TopicTranslationRepository;
import com.cdurgun.learning.repository.UserRepository;
import com.cdurgun.learning.repository.UserTopicProgressRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * Giriş yapmış kullanıcılar için ders tamamlama durumu okuma ve güncelleme servisi.
 *
 * <p>İlerleme dilden bağımsız olarak {@link Topic} seviyesinde saklanır; ancak bir dersin
 * tamamlandı olarak işaretlenebilmesi için çağrının yapıldığı dilde yayında olması gerekir
 * (henüz yayında olmayan taslak konular elle POST atılarak işaretlenemez).</p>
 */
@Service
public class UserTopicProgressService {

    private final UserTopicProgressRepository progressRepository;
    private final UserRepository userRepository;
    private final TopicRepository topicRepository;
    private final TopicTranslationRepository topicTranslationRepository;

    public UserTopicProgressService(UserTopicProgressRepository progressRepository,
                                    UserRepository userRepository,
                                    TopicRepository topicRepository,
                                    TopicTranslationRepository topicTranslationRepository) {
        this.progressRepository = progressRepository;
        this.userRepository = userRepository;
        this.topicRepository = topicRepository;
        this.topicTranslationRepository = topicTranslationRepository;
    }

    @Transactional(readOnly = true)
    public Set<String> findCompletedTopicSlugs(String rawEmail) {
        if (rawEmail == null || rawEmail.isBlank()) {
            return Set.of();
        }
        String normalizedEmail = UserRegistrationService.normalizeEmail(rawEmail);
        List<String> slugs = progressRepository.findCompletedTopicSlugsByUserEmail(normalizedEmail);
        return slugs.isEmpty() ? Set.of() : Set.copyOf(slugs);
    }

    @Transactional
    public boolean setCompleted(String rawEmail, String topicSlug, Language language, boolean completed) {
        if (rawEmail == null || rawEmail.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Giriş gerekli");
        }
        String normalizedEmail = UserRegistrationService.normalizeEmail(rawEmail);
        User user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Kullanıcı bulunamadı"));

        Topic topic = topicRepository.findBySlug(topicSlug)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Konu bulunamadı: " + topicSlug));

        boolean publishedInLanguage = topicTranslationRepository
                .findByTopicIdAndLanguage(topic.getId(), language)
                .map(TopicTranslation::isPublished)
                .orElse(false);
        if (!publishedInLanguage) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Bu içerik " + language.getCode() + " dilinde henüz yayında değil: " + topicSlug);
        }

        if (completed) {
            progressRepository.insertIgnore(user.getId(), topic.getId(), LocalDateTime.now());
            return true;
        }
        progressRepository.deleteByUserIdAndTopicId(user.getId(), topic.getId());
        return false;
    }
}
