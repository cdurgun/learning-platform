package com.cdurgun.learning.controller;

import com.cdurgun.learning.config.AiTutorSettings;
import com.cdurgun.learning.config.CourseAccessPolicy;
import com.cdurgun.learning.domain.Language;
import com.cdurgun.learning.domain.Topic;
import com.cdurgun.learning.domain.TopicTranslation;
import com.cdurgun.learning.domain.TopicVideo;
import com.cdurgun.learning.repository.TopicRepository;
import com.cdurgun.learning.repository.TopicVideoRepository;
import com.cdurgun.learning.service.CatalogNames;
import com.cdurgun.learning.repository.TopicTranslationRepository;
import com.cdurgun.learning.service.ContentResolver;
import com.cdurgun.learning.service.MarkdownService;
import com.cdurgun.learning.service.NavigationService;
import com.cdurgun.learning.service.PdfExportService;
import com.cdurgun.learning.service.QuizService;
import com.cdurgun.learning.web.LessonVideoView;
import com.cdurgun.learning.web.SummaryFormatter;
import com.cdurgun.learning.web.nav.CourseNav;
import com.cdurgun.learning.web.nav.SequencedTopic;
import com.cdurgun.learning.web.quiz.QuizSubmitRequest;
import com.cdurgun.learning.web.quiz.QuizSubmitResponse;
import com.cdurgun.learning.web.quiz.QuizSummary;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

@Controller
public class TopicController {

    private static final String TITLE_SITE_SUFFIX = " | LearnForgeX";
    private static final int MAX_TITLE_LENGTH = 60;
    private static final int MAX_RELATED_TOPICS = 3;
    private static final Pattern YOUTUBE_VIDEO_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{11}$");

    private final TopicRepository topicRepository;
    private final TopicTranslationRepository topicTranslationRepository;
    private final TopicVideoRepository topicVideoRepository;
    private final ContentResolver contentResolver;
    private final MarkdownService markdownService;
    private final NavigationService navigationService;
    private final MessageSource messageSource;
    private final PdfExportService pdfExportService;
    private final QuizService quizService;
    private final CourseAccessPolicy courseAccessPolicy;
    private final CatalogNames catalogNames;
    private final AiTutorSettings aiTutorSettings;

    public TopicController(TopicRepository topicRepository,
                            TopicTranslationRepository topicTranslationRepository,
                            TopicVideoRepository topicVideoRepository,
                            ContentResolver contentResolver,
                            MarkdownService markdownService,
                            NavigationService navigationService,
                            MessageSource messageSource,
                            PdfExportService pdfExportService,
                            QuizService quizService,
                            CourseAccessPolicy courseAccessPolicy,
                            CatalogNames catalogNames,
                            AiTutorSettings aiTutorSettings) {
        this.topicRepository = topicRepository;
        this.topicTranslationRepository = topicTranslationRepository;
        this.topicVideoRepository = topicVideoRepository;
        this.contentResolver = contentResolver;
        this.markdownService = markdownService;
        this.navigationService = navigationService;
        this.messageSource = messageSource;
        this.pdfExportService = pdfExportService;
        this.quizService = quizService;
        this.courseAccessPolicy = courseAccessPolicy;
        this.catalogNames = catalogNames;
        this.aiTutorSettings = aiTutorSettings;
    }

    /**
     * Eski (Faz 63'e kadar geçerli) {@code /topics/{slug}?lang=..} URL'lerine gelen
     * istekleri yeni path-bazlı adrese kalıcı olarak (301) yönlendirir. Bu, hem
     * kullanıcının kendi tarayıcısında/yer imlerinde kalmış eski linkleri kırmamak
     * hem de Google zaten bu eski URL'yi taramışsa index'ini yeni adrese aktarmasını
     * sağlamak için gerekli — bkz. Faz 64 notu. `lang` eksik/geçersizse eski
     * `LangParamLocaleResolver`'ın varsayılanıyla (EN) aynı davranışı koruyoruz.
     */
    @GetMapping("/topics/{slug}")
    public ResponseEntity<Void> legacyRedirect(@PathVariable String slug,
                                                @RequestParam(required = false) String lang) {
        Language language = resolveLegacyLanguage(lang);
        return ResponseEntity.status(HttpStatus.MOVED_PERMANENTLY)
                .location(URI.create("/" + language.getCode() + "/topics/" + slug))
                .build();
    }

    /**
     * `{lang:en|tr}` regex kısıtı, `HomeController.index()`'teki aynı gerekçeyle
     * eklendi: yalnızca gerçek dil kodları bu mapping'e düşsün, başka hiçbir tek/çok
     * segmentli yol yanlışlıkla buraya sapmasın.
     */
    @GetMapping("/{lang:en|tr}/topics/{slug}")
    public String show(@PathVariable String lang,
                        @PathVariable String slug,
                        Model model) {
        Language language = Language.fromCode(lang);

        // Konu gerçekten yoksa bu gerçek bir 404'tür. Category + Course'u join fetch ile
        // birlikte getiriyoruz — breadcrumb ve prev/next bunlara ihtiyaç duyuyor, ve bunu
        // lazy-loading'e/open-in-view'a bırakmak yerine tek sorguda açıkça çözmek istiyoruz.
        Topic topic = topicRepository.findBySlugWithCategoryAndCourse(slug)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Konu bulunamadı: " + slug));

        Language otherLanguage = language.other();
        boolean otherLanguageAvailable = isPublished(topic.getId(), otherLanguage);

        model.addAttribute("topic", topic);
        model.addAttribute("language", language);
        model.addAttribute("otherLanguage", otherLanguage);
        model.addAttribute("otherLanguageAvailable", otherLanguageAvailable);
        List<CourseNav> nav = navigationService.buildNavigation(language);
        model.addAttribute("nav", nav);
        model.addAttribute("activeTopicSlug", slug);

        // Breadcrumb: Ana Sayfa > Kategori > Konu (Kurs crumb'ını bilerek eklemedik —
        // şu an tek kurs var ve o zaten "Ana Sayfa" ile aynı adrese gidiyor, iki crumb'ın
        // aynı linke gitmesi kafa karıştırırdı).
        model.addAttribute("categoryName", catalogNames.category(topic.getCategory(), language));
        model.addAttribute("courseName", catalogNames.course(topic.getCategory().getCourse(), language));

        Optional<TopicTranslation> translation = topicTranslationRepository
                .findByTopicIdAndLanguage(topic.getId(), language)
                .filter(TopicTranslation::isPublished);

        model.addAttribute("pageTitle", pageTitle(translation.map(this::seoTitleOrTitle).orElse(slug)));

        if (translation.isEmpty()) {
            // Konu var ama bu dilde yayında değil: 404 değil, kullanıcı dostu bir sayfa.
            model.addAttribute("contentAvailable", false);
            model.addAttribute("unavailableMessage", buildUnavailableMessage(language));
            return "topic";
        }

        Optional<String> rawMarkdown = contentResolver.resolve(slug, language);
        if (rawMarkdown.isEmpty()) {
            // Çeviri DB'de yayında ama dosya bulunamadı (veri tutarsızlığı) — güvenli tarafta kal.
            model.addAttribute("contentAvailable", false);
            model.addAttribute("unavailableMessage", buildUnavailableMessage(language));
            return "topic";
        }

        model.addAttribute("contentAvailable", true);
        // AI Tutor paneli (adım 11) yalnızca ADMIN'e çizilir (topic.html, isAdmin); bu yalnızca
        // "açık mı" bilgisidir -- yapılandırmanın hiçbir değeri sayfaya gitmez.
        model.addAttribute("aiTutorAvailable", aiTutorSettings.isUsable());
        model.addAttribute("translation", translation.get());
        model.addAttribute("summaryHtml", SummaryFormatter.toHtml(translation.get().getSummary()));
        List<LessonVideoView> lessonVideos = resolveLessonVideos(topic.getId(), language, translation.get().getTitle());
        model.addAttribute("lessonVideos", lessonVideos);
        model.addAttribute("showVideoSubtitleBadge",
                language == Language.TR && lessonVideos.stream().anyMatch(v -> "en".equals(v.audioLanguage())));

        MarkdownService.MarkdownRenderResult rendered =
                markdownService.render(rawMarkdown.get(), slug, expectedOutputLabel(language));
        model.addAttribute("contentHtml", MarkdownService.demoteH1(rendered.html()));
        model.addAttribute("toc", rendered.toc());

        Optional<QuizSummary> quiz = quizService.findQuiz(topic.getId(), language);
        // Ders içeriği herkese açık, quiz ise CourseAccessPolicy'ye tabi: erişimi olmayan
        // ziyaretçi için sorular hiç yüklenmez, template bir giriş çağrısı gösterir.
        boolean quizAccessible = courseAccessPolicy.currentUserCanAccess(topic.getCategory().getCourse().getSlug());
        model.addAttribute("quiz", quizAccessible ? quiz.orElse(null) : null);
        model.addAttribute("quizQuestions",
                quizAccessible ? quiz.map(q -> quizService.loadQuiz(q.id())).orElse(List.of()) : List.of());
        model.addAttribute("quizLocked", quiz.isPresent() && !quizAccessible);

        addPreviousAndNext(model, topic, slug, language, nav);

        return "topic";
    }

    /**
     * Faz B: sabit quiz submit, artık herhangi bir konunun herhangi bir quiz'ine
     * genellenmiş (eskiden yalnızca enum'a hardcode'du, bkz. Faz 81). Business
     * logic burada YOK, tamamı QuizService'te (bkz. mimari kuralı).
     */
    @PostMapping("/{lang:en|tr}/topics/{topicSlug}/quiz/{quizSlug}/submit")
    @ResponseBody
    public ResponseEntity<QuizSubmitResponse> submitQuiz(@PathVariable String lang,
                                                           @PathVariable String topicSlug,
                                                           @PathVariable String quizSlug,
                                                           @RequestBody QuizSubmitRequest request) {
        Language language = Language.fromCode(lang);
        QuizSummary quiz = quizService.resolveQuiz(topicSlug, language, quizSlug)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Quiz bulunamadı: " + topicSlug + "/" + quizSlug));
        return ResponseEntity.ok(quizService.submit(quiz.id(), request));
    }

    /**
     * Faz 77: "PDF İndir". {@code show()}'a KASITLI OLARAK dokunulmadı (bkz. CLAUDE.md
     * "ilgisiz kodu refactor etme") -- bu metot, aynı içerik-çözümleme adımlarını (translation
     * yayında mı, markdown dosyası var mı, {@code MarkdownService.render}) kendi başına, küçük
     * bir tekrarla yapıyor; ikisi de aynı iki kaynağa (DB + {@code content/{lang}/{slug}.md})
     * bakıyor, bu yüzden davranışları asla birbirinden sapamaz. Çeviri bu dilde yayında değilse
     * (ya da dosya eksikse) 404 döner -- {@code show()}'daki "dostane mesaj" burada anlamsız,
     * çünkü buton zaten yalnızca {@code contentAvailable=true} iken gösteriliyor (bkz.
     * topic.html); bu 404, yalnızca eski bir bookmark/doğrudan URL isteği gibi kenar
     * durumlar için bir güvenlik ağı.
     */
    @GetMapping("/{lang:en|tr}/topics/{slug}/pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable String lang, @PathVariable String slug) {
        Language language = Language.fromCode(lang);

        Topic topic = topicRepository.findBySlugWithCategoryAndCourse(slug)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Konu bulunamadı: " + slug));

        TopicTranslation translation = topicTranslationRepository
                .findByTopicIdAndLanguage(topic.getId(), language)
                .filter(TopicTranslation::isPublished)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Bu içerik " + lang + " dilinde henüz yayında değil: " + slug));

        String rawMarkdown = contentResolver.resolve(slug, language)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "İçerik dosyası bulunamadı: " + slug));

        MarkdownService.MarkdownRenderResult rendered =
                markdownService.render(rawMarkdown, slug, expectedOutputLabel(language));
        byte[] pdfBytes = pdfExportService.renderTopicPdf(topic, translation, language, rendered.html());

        String filename = slug + "-" + lang + ".pdf";
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                // PDF, ders sayfasının birebir kopyasıdır; arama motorları onu ayrı bir sonuç
                // olarak indexlemesin (kopya içerik) -- indexlenen adres ders sayfasının kendisi.
                .header("X-Robots-Tag", "noindex")
                .body(pdfBytes);
    }

    /**
     * Kursun tüm (bu dilde yayınlanmış) konularını sırayla tarayıp mevcut konunun bir
     * öncekini/sonrakini bulur. Kategori sınırını geçmek otomatik olur çünkü sıra zaten
     * kategori sort_order + konu sort_order'a göre kurulu — bkz. buildCourseSequence.
     */
    private void addPreviousAndNext(Model model, Topic topic, String slug, Language language, List<CourseNav> nav) {
        List<SequencedTopic> sequence = navigationService.buildCourseSequence(
                topic.getCategory().getCourse().getId(), language);

        int currentIndex = -1;
        for (int i = 0; i < sequence.size(); i++) {
            if (sequence.get(i).slug().equals(slug)) {
                currentIndex = i;
                break;
            }
        }

        SequencedTopic previous = currentIndex > 0 ? sequence.get(currentIndex - 1) : null;
        SequencedTopic next = (currentIndex != -1 && currentIndex < sequence.size() - 1)
                ? sequence.get(currentIndex + 1) : null;

        model.addAttribute("previousTopic", previous);
        model.addAttribute("nextTopic", next);
        model.addAttribute("relatedTopics", NavigationService.selectRelatedInCategory(
                nav,
                topic.getCategory().getCourse().getSlug(),
                topic.getCategory().getSlug(),
                slug,
                previous != null ? previous.slug() : null,
                next != null ? next.slug() : null,
                MAX_RELATED_TOPICS));
    }

    private String seoTitleOrTitle(TopicTranslation translation) {
        return translation.getSeoTitle() != null ? translation.getSeoTitle() : translation.getTitle();
    }

    /**
     * Arama motorları başlığın kabaca ilk 60 karakterini gösterir. Site adı eki yalnızca
     * sığıyorsa eklenir -- uzun bir başlıkta asıl anahtar kelimelerin yerini almasın.
     */
    static String pageTitle(String title) {
        String withSiteName = title + TITLE_SITE_SUFFIX;
        return withSiteName.length() <= MAX_TITLE_LENGTH ? withSiteName : title;
    }

    private Language resolveLegacyLanguage(String lang) {
        if (lang == null) {
            return Language.EN;
        }
        try {
            return Language.fromCode(lang);
        } catch (IllegalArgumentException e) {
            return Language.EN;
        }
    }

    private boolean isPublished(Long topicId, Language language) {
        return topicTranslationRepository.findByTopicIdAndLanguage(topicId, language)
                .map(TopicTranslation::isPublished)
                .orElse(false);
    }

    /** Kod örneklerinin altındaki çıktı panelinin başlığı, sayfanın kendi dilinde. */
    private String expectedOutputLabel(Language language) {
        return messageSource.getMessage("example.expectedOutput", null, Locale.forLanguageTag(language.getCode()));
    }

    /**
     * "Bu içerik Türkçe dilde henüz mevcut değil." / "This content is not yet available
     * in English." — Türkçe ve İngilizce cümle yapısında dil adının konumu farklı olduğu
     * için tek bir prefix+isim+suffix şablonu ikisine birden uymuyor. Bu yüzden
     * {topic.unavailable} mesajı {0} parametreli tanımlanıyor ve kelime sırasını her
     * dil kendi mesaj dosyasında belirliyor; parametre olarak da hedef dilin adını YİNE
     * o dilin kendi locale'inde çözüyoruz (örn. eksik olan İngilizce ise "English",
     * eksik olan Türkçe ise "Türkçe" — {@code language.name} anahtarı üzerinden).
     */
    private List<LessonVideoView> resolveLessonVideos(Long topicId, Language language, String lessonTitle) {
        List<TopicVideo> candidates = topicVideoRepository.findForTopicAndLanguage(topicId, language);
        if (candidates.isEmpty()) {
            return List.of();
        }
        boolean hasLanguageSpecific = candidates.stream().anyMatch(v -> v.getLanguage() == language);
        List<LessonVideoView> views = new ArrayList<>();
        int displayPosition = 1;
        for (TopicVideo candidate : candidates) {
            if (hasLanguageSpecific ? candidate.getLanguage() != language : candidate.getLanguage() != null) {
                continue;
            }
            String videoId = normalizeYoutubeVideoId(candidate.getYoutubeVideoId());
            if (videoId == null) {
                continue;
            }
            String partTitle = candidate.getTitle() != null ? candidate.getTitle().trim() : "";
            String fullTitle = buildVideoFullTitle(lessonTitle, partTitle);
            String audioLang = candidate.getAudioLanguage() != null
                    ? candidate.getAudioLanguage().getCode()
                    : Language.EN.getCode();
            views.add(new LessonVideoView(
                    displayPosition++,
                    videoId,
                    partTitle.isEmpty() ? lessonTitle : partTitle,
                    fullTitle,
                    audioLang,
                    candidate.getUploadDate()));
        }
        return List.copyOf(views);
    }

    static String buildVideoFullTitle(String lessonTitle, String partTitle) {
        if (partTitle == null || partTitle.isBlank() || partTitle.equalsIgnoreCase(lessonTitle)) {
            return lessonTitle;
        }
        return lessonTitle + " — " + partTitle;
    }

    static String normalizeYoutubeVideoId(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return YOUTUBE_VIDEO_ID_PATTERN.matcher(trimmed).matches() ? trimmed : null;
    }

    private String buildUnavailableMessage(Language language) {
        Locale locale = Locale.forLanguageTag(language.getCode());
        String languageName = messageSource.getMessage("language.name", null, locale);
        return messageSource.getMessage("topic.unavailable", new Object[]{languageName}, locale);
    }
}
