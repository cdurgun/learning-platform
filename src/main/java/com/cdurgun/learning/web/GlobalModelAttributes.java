package com.cdurgun.learning.web;

import com.cdurgun.learning.domain.Language;
import com.cdurgun.learning.domain.User;
import com.cdurgun.learning.repository.UserRepository;
import com.cdurgun.learning.service.QuizNavigationService;
import com.cdurgun.learning.service.UserTopicProgressService;
import com.cdurgun.learning.web.nav.QuizNav;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Tüm {@code @Controller}'lara ortak model attribute'ları enjekte eder:
 * {@code baseUrl}'i (protokol + host, sonda "/" YOK — {@code app.base-url}, bkz.
 * {@code application.yml}/{@code application-prod.yml}) her template'e otomatik olarak
 * sağlamak, böylece hreflang/canonical/Open Graph/JSON-LD gibi MUTLAK URL gerektiren
 * SEO etiketleri her sayfada tekrar tekrar `@Value` enjekte etmeden kurulabiliyor —
 * bkz. Faz 65 notu. Ayrıca {@code currentUserDisplayName}'i (girişli değilse
 * {@code null}) navbar'ın "Sign in" / "[Kullanıcı Adı] [Logout]" durumunu
 * belirleyebilmesi için sağlar (bkz. {@code fragments/layout.html :: navbar}) —
 * her controller'ın kendi metodunda ayrı ayrı {@code Authentication} enjekte edip
 * model'e eklemesine gerek kalmasın diye.
 *
 * <p>Spring bu {@code @ModelAttribute} metotlarını HER {@code @RequestMapping} çağrısından
 * önce çalıştırır, ama {@code ResponseEntity} döndüren metotlar (örn.
 * {@code HomeController#root}, {@code TopicController#legacyRedirect},
 * {@code SitemapController}) bir view render etmediği için doldurulan {@code Model}
 * hiçbir zaman kullanılmaz — pratik etkisi sıfır, sadece anlamsız bir no-op.</p>
 *
 * <p>{@code quizNav} de burada, {@code baseUrl} gibi sitewide enjekte edilir (bkz. plan,
 * "Web layer") -- var olan {@code nav} (CourseNav) attribute'unun aksine (yalnızca
 * HomeController/TopicController'da, sayfa bazlı opt-in), Quiz Area kataloğu her sayfada
 * sidebar'da görünmesi gereken küçük, sabit bir liste olduğu için BİLİNÇLİ OLARAK global
 * yapıldı -- bu, her `@RequestMapping` çağrısında bir DB sorgusu (join-fetch, ucuz) çalışır
 * anlamına gelir, `nav`'ın sayfa-bazlı opt-in deseninden küçük bir bilinçli sapma.</p>
 */
@ControllerAdvice
public class GlobalModelAttributes {

    private static final Pattern GA4_MEASUREMENT_ID_PATTERN = Pattern.compile("^G-[A-Za-z0-9]+$");

    private final String baseUrl;
    private final UserRepository userRepository;
    private final QuizNavigationService quizNavigationService;
    private final UserTopicProgressService userTopicProgressService;
    private final boolean consentEnabled;
    private final String ga4MeasurementId;

    public GlobalModelAttributes(@Value("${app.base-url}") String baseUrl, UserRepository userRepository,
                                  QuizNavigationService quizNavigationService,
                                  UserTopicProgressService userTopicProgressService,
                                  @Value("${app.analytics.consent-enabled:false}") boolean consentEnabled,
                                  @Value("${app.analytics.ga4-measurement-id:}") String ga4MeasurementId) {
        this.baseUrl = baseUrl;
        this.userRepository = userRepository;
        this.quizNavigationService = quizNavigationService;
        this.userTopicProgressService = userTopicProgressService;
        this.consentEnabled = consentEnabled;
        this.ga4MeasurementId = normalizeGa4MeasurementId(ga4MeasurementId);
    }

    /**
     * Çerez onayı banner'ının ve footer'daki "Çerez ayarları" linkinin render edilip
     * edilmeyeceği (bkz. {@code fragments/layout.html :: footer}). Varsayılan
     * {@code false}: yalnızca {@code ANALYTICS_CONSENT_ENABLED=true} ile açılır.
     */
    @ModelAttribute("consentEnabled")
    public boolean consentEnabled() {
        return consentEnabled;
    }

    /**
     * GA4 Measurement ID'si ({@code G-...}). Fail-closed: yalnızca çerez onayı açıksa,
     * geçerli biçimde yapılandırılmışsa ve istek bir admin rotası değilse enjekte edilir.
     * Değer yalnızca onay banner'ının {@code data-ga4-id} niteliğine yazılır; tarayıcı
     * ziyaretçi "Kabul Et" demeden Google'a hiçbir istek göndermez ({@code static/js/consent.js}).
     */
    @ModelAttribute("ga4MeasurementId")
    public String ga4MeasurementId(HttpServletRequest request) {
        if (!consentEnabled || ga4MeasurementId == null) {
            return null;
        }
        if (request != null && isAdminPath(request.getRequestURI())) {
            return null;
        }
        return ga4MeasurementId;
    }

    static String normalizeGa4MeasurementId(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return GA4_MEASUREMENT_ID_PATTERN.matcher(trimmed).matches() ? trimmed : null;
    }

    private static boolean isAdminPath(String requestUri) {
        if (requestUri == null) {
            return false;
        }
        return requestUri.matches("^/(?:en|tr)/admin(?:/.*)?$");
    }

    @ModelAttribute("baseUrl")
    public String baseUrl() {
        return baseUrl;
    }

    /**
     * {@code config.LangPath} (auth handler'larının login/logout sonrası dil çözümlemesi
     * için kullandığı aynı mantık) paket-private olduğu için buraya paylaşılamıyor --
     * {@code LangPath}'in kendi javadoc'unun da açıkladığı gibi, bu proje bu tek satırlık
     * "URI'nin ilk path segmentini oku" mantığını cross-package paylaşım yerine küçük,
     * bağımsız bir kopya olarak tekrarlamayı tercih ediyor; burada da AYNI hassas
     * gerekçeyle tekrarlanıyor.
     */
    @ModelAttribute("quizNav")
    public List<QuizNav> quizNav(HttpServletRequest request) {
        return quizNavigationService.buildQuizNav(resolveLanguage(request.getRequestURI()));
    }

    private static Language resolveLanguage(String requestUri) {
        String withoutLeadingSlash = requestUri.startsWith("/") ? requestUri.substring(1) : requestUri;
        int nextSlash = withoutLeadingSlash.indexOf('/');
        String firstSegment = nextSlash == -1 ? withoutLeadingSlash : withoutLeadingSlash.substring(0, nextSlash);

        try {
            return Language.fromCode(firstSegment);
        } catch (IllegalArgumentException e) {
            return Language.EN;
        }
    }

    /**
     * Anonim kullanıcıda Spring Security bir {@code AnonymousAuthenticationToken}
     * enjekte eder ({@code authentication} asla {@code null} olmaz) — principal'ın
     * {@code "anonymousUser"} string'i olup olmadığına bakmak, gerçek girişli bir
     * kullanıcıyı ayırt etmenin standart yolu. {@code authentication.getName()}
     * login'de kullanılan username'i (email) döndürür — navbar'da email değil
     * {@code display_name} göstermek istediğimiz için burada tek bir ek sorguyla
     * {@link com.cdurgun.learning.domain.User}'a bakıyoruz.
     */
    @ModelAttribute("currentUserDisplayName")
    public String currentUserDisplayName(Authentication authentication) {
        if (!isAuthenticatedUser(authentication)) {
            return null;
        }
        return userRepository.findByEmail(authentication.getName())
                .map(User::getDisplayName)
                .orElse(authentication.getName());
    }

    /**
     * Giriş yapmış kullanıcının tamamladığı derslerin slug kümesi. Anonim ziyaretçide
     * veritabanına hiç gidilmez ({@code Set.of()}); girişli kullanıcıda sayfa başına tek
     * bir hafif sorgu çalışır ve sidebar, anasayfa, kurs ve ders şablonları bu kümeyi paylaşır.
     */
    @ModelAttribute("completedTopicSlugs")
    public Set<String> completedTopicSlugs(Authentication authentication) {
        if (!isAuthenticatedUser(authentication) || userTopicProgressService == null) {
            return Set.of();
        }
        return userTopicProgressService.findCompletedTopicSlugs(authentication.getName());
    }

    private static boolean isAuthenticatedUser(Authentication authentication) {
        return authentication != null
                && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken)
                && !"anonymousUser".equals(authentication.getPrincipal());
    }

    /**
     * Sidebar'da yalnızca ADMIN'e görünmesi gereken bağlantılar (örn. "Soru İncelemesi")
     * için -- {@code SecurityConfig}'in {@code /{lang:en|tr}/admin/**} için zaten
     * uyguladığı {@code hasRole("ADMIN")} kuralıyla AYNI yetki kaynağını (Spring
     * Security'nin authority listesi) okur, yeni bir yetkilendirme mekanizması
     * KURMAZ -- bu yalnızca o var olan kararın template'te bir YANSIMASI, kendi
     * başına bir erişim kontrolü DEĞİL (gerçek erişim kontrolü hâlâ tamamen
     * {@code SecurityConfig}'te).
     */
    @ModelAttribute("isAdmin")
    public boolean isAdmin(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return false;
        }
        return authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }
}
