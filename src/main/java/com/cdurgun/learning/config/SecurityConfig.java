package com.cdurgun.learning.config;

import com.cdurgun.learning.service.GoogleOidcUserService;
import com.cdurgun.learning.service.PendingGoogleSignInException;
import com.cdurgun.learning.web.auth.GoogleSignInSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.DefaultRedirectStrategy;
import org.springframework.security.web.RedirectStrategy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.authentication.DelegatingAuthenticationEntryPoint;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationFailureHandler;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationSuccessHandler;
import org.springframework.security.web.authentication.logout.SimpleUrlLogoutSuccessHandler;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;

import java.io.IOException;

/**
 * Session-based, form-login kimlik doğrulaması (bkz. auth planı bölüm "Authentication
 * architecture" — JWT/OAuth2 BİLİNÇLİ OLARAK kullanılmıyor, bu sunucu tarafında render
 * edilen bir Thymeleaf uygulaması). Anasayfa ve TÜM kursların ders içeriği (konu
 * sayfaları, PDF) anonim erişime açık; Java dışındaki kursların quiz'leri ve
 * Practice'i giriş gerektirir -- kural {@link CourseAccessPolicy}'de.
 *
 * <p>Login/register/logout URL'leri, projenin geri kalanıyla aynı desende
 * {@code {lang:en|tr}} path değişkeni taşır (bkz. CLAUDE.md "Mimari" — dil her zaman
 * path'te, query parametresi değil). Spring Security 6+'nın varsayılan
 * {@code PathPatternRequestMatcher}'ı MVC ile aynı {@code {lang:en|tr}} söz dizimini
 * desteklediği için {@code loginProcessingUrl}/{@code logoutUrl} de doğrudan bu
 * kalıpla verilebiliyor — ayrı bir wildcard/regex çözümüne gerek yok. Başarı/hata/
 * logout handler'ları, hangi dilin path'te geldiğini isteğin URI'sinden okuyup
 * yönlendirmeyi o dile göre kurar (bkz. {@link LangPath}).</p>
 *
 * <p>"Google ile devam et" ({@code oauth2Login}, OpenID Connect) AYNI session modeline
 * eklenen ikinci bir giriş yolu -- token tabanlı bir oturum DEĞİL: Google'ın ID token'ı
 * yalnızca girişte kimliği doğrulamak için kullanılır, sonrası aynı session. Yalnızca
 * Google istemcisi yapılandırılmışsa kurulur (bkz. {@link GoogleSignInConfig}).</p>
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String LOGIN_PAGE = "/en/login";

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    /**
     * Spring'in varsayılanıyla aynı (session'da tutulan) CSRF token deposu, açıkça
     * veriliyor: Google'ın bekleyen-kimlik adımı token'ı AYNI depodan düşürüyor.
     */
    private final CsrfTokenRepository csrfTokenRepository = new HttpSessionCsrfTokenRepository();

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   CourseAccessPolicy courseAccessPolicy,
                                                   ObjectProvider<ClientRegistrationRepository> clientRegistrations,
                                                   GoogleOidcUserService googleOidcUserService) throws Exception {
        http
                .authorizeHttpRequests(authorize -> authorize
                        // Question Review (Faz A, henüz UI/controller'ı yok -- yalnızca kural
                        // önden hazır) -- CustomUserDetailsService zaten her girişli kullanıcıya
                        // "ROLE_" + role.name() authority'sini veriyor (bkz. Role enum'u,
                        // Faz 138'den beri var, hiç kullanılmıyordu), burada onu ilk kez
                        // kullanan tek kural. .anyRequest().permitAll()'dan ÖNCE gelmeli --
                        // Spring Security zincirinde ilk eşleşen kural kazanır.
                        .requestMatchers("/{lang:en|tr}/admin/**").hasRole("ADMIN")
                        // Course seviyesi quiz erişimi: anonim kullanıcı yalnızca Java kursunun,
                        // girişli kullanıcı tüm kursların quiz'lerine. Kural CourseAccessPolicy'de
                        // -- burada yalnızca course'u URL'den belirlenebilen rotalara bağlanıyor.
                        // Ders içeriğinin kendisi (topic sayfası + PDF) BİLİNÇLİ OLARAK bu kalıpların
                        // dışında, tüm kurslarda anonim okumaya açık (arama motorları dahil). topics
                        // kalıbı yalnızca sabit quiz submit'i kapsar; quiz kalıbı Quiz Area oynatma +
                        // submit'i kapsar, /{lang}/quiz kataloğu eşleşmez (yalnızca isim listeler).
                        // Course'u istek gövdesinden/havuzdan belirlenen Practice ve Quiz Area
                        // submit'in soru-id kontrolü PracticeService'te, AYNI policy ile.
                        .requestMatchers("/{lang:en|tr}/topics/{slug}/quiz/**")
                        .access(courseAccessPolicy.topicQuizAccess())
                        .requestMatchers("/{lang:en|tr}/quiz/{definitionSlug}", "/{lang:en|tr}/quiz/{definitionSlug}/**")
                        .access(courseAccessPolicy.quizDefinitionAccess())
                        // Ders ilerleme işaretleme yalnızca girişli kullanıcılar içindir (CSRF açık).
                        .requestMatchers(HttpMethod.POST, "/{lang:en|tr}/topics/{slug}/progress").authenticated()
                        // Geri kalan her şey (anasayfa, ders içeriği, Practice API -- course
                        // kontrolü serviste --, AI ingestion -- kendi X-Api-Key interceptor'ıyla
                        // zaten korunuyor) anonim erişime açık.
                        .anyRequest().permitAll())
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokenRepository)
                        // Bu dört uç nokta, anonim JSON POST'lar: ingestion n8n'den (tarayıcı
                        // session'ı yok) geliyor; sabit quiz submit'i ve Quiz Area submit'i
                        // (Faz 139) `quiz.js` düz `fetch()` ile çağırıyor ve hiçbir CSRF
                        // header'ı GÖNDERMİYOR -- CSRF koruması eklemek bunu GERÇEKTEN kırardı
                        // (403). Practice submit'in şu an hiç UI/istemcisi yok (saf bir JSON
                        // API -- bkz. PracticeController javadoc'u) ama aynı anonim/oturumsuz
                        // kullanım deseni beklendiği için aynı muafiyete eklendi. Ingest zaten
                        // kendi X-Api-Key mekanizmasıyla korunuyor; quiz/practice/Quiz Area
                        // submit'in hassas bir yan etkisi yok (bir cevabı puanlamaktan başka
                        // bir şey yapmıyor) -- bu yüzden CSRF'ten bilinçli olarak muaf tutuldu.
                        // Yeni bir anonim/oturumsuz POST API eklenirse aynı muafiyet listesine
                        // eklenmeli (bkz. CLAUDE.md "Mimari" bölümü).
                        .ignoringRequestMatchers(
                                "/api/internal/**",
                                "/{lang:en|tr}/topics/*/quiz/*/submit",
                                "/{lang:en|tr}/practice/submit",
                                "/{lang:en|tr}/quiz/*/submit"))
                // Korunan bir kaynağa anonim erişim: sayfalar login sayfasına 302 ile yönlenir
                // (formLogin'in varsayılanıyla aynı -- /admin/** dahil), ama JSON uç noktaları
                // (quiz.js'in fetch() ile çağırdığı submit'ler + Practice API) yönlendirme
                // yerine gövdesiz 401 alır -- aksi halde fetch() yönlendirmeyi sessizce takip
                // edip login HTML'ini 200 olarak alırdı. Varsayılan entry point AÇIKÇA login
                // sayfası olarak veriliyor: yalnızca defaultAuthenticationEntryPointFor(...)
                // eklemek, ilk kaydı (401) TÜM diğer istekler için varsayılan yapıyordu.
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(DelegatingAuthenticationEntryPoint.builder()
                                .addEntryPointFor(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                                        new OrRequestMatcher(
                                                PathPatternRequestMatcher.pathPattern("/{lang:en|tr}/topics/*/quiz/*/submit"),
                                                PathPatternRequestMatcher.pathPattern("/{lang:en|tr}/quiz/*/submit"),
                                                PathPatternRequestMatcher.pathPattern("/{lang:en|tr}/practice/submit"),
                                                PathPatternRequestMatcher.pathPattern("/{lang:en|tr}/practice"),
                                                // AI Tutor JSON uç noktaları (ai-tutor.js'in fetch()'i). CSRF
                                                // muafiyetinde BİLİNÇLİ OLARAK yoklar: oturum adına para harcarlar.
                                                PathPatternRequestMatcher.pathPattern("/{lang:en|tr}/admin/ai-tutor/messages"),
                                                PathPatternRequestMatcher.pathPattern("/{lang:en|tr}/admin/ai-tutor/conversations/*"),
                                                // Ders ilerleme toggle'ı: JS fetch() (Accept: application/json) oturum
                                                // düşmüşse 401 alır, JS kapalı standart form POST ise 302 ile login'e gider.
                                                request -> PathPatternRequestMatcher.pathPattern(
                                                        HttpMethod.POST, "/{lang:en|tr}/topics/*/progress").matches(request)
                                                        && wantsJson(request)))
                                .defaultEntryPoint(new LoginUrlAuthenticationEntryPoint(LOGIN_PAGE))
                                .build()))
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
                .formLogin(form -> form
                        .loginPage(LOGIN_PAGE)
                        .loginProcessingUrl("/{lang:en|tr}/login")
                        .successHandler(loginSuccessHandler())
                        .failureHandler(loginFailureHandler())
                        .permitAll())
                .logout(logout -> logout
                        .logoutUrl("/{lang:en|tr}/logout")
                        .logoutSuccessHandler(logoutSuccessHandler())
                        .permitAll());

        ClientRegistrationRepository googleClient = clientRegistrations.getIfAvailable();
        if (googleClient != null) {
            http.oauth2Login(oauth2 -> oauth2
                    // Form login'le aynı giriş sayfası -- aksi halde Spring kendi varsayılan
                    // login sayfasını üretip korunan sayfaları doğrudan Google'a yollardı.
                    .loginPage(LOGIN_PAGE)
                    .clientRegistrationRepository(googleClient)
                    // Google'ın access token'ı uygulama genelinde bellekte değil, yalnızca
                    // kullanıcının session'ında durur ve logout'la birlikte silinir.
                    .authorizedClientRepository(new HttpSessionOAuth2AuthorizedClientRepository())
                    .userInfoEndpoint(userInfo -> userInfo.oidcUserService(googleOidcUserService))
                    .successHandler(googleSuccessHandler())
                    .failureHandler(googleFailureHandler())
                    .permitAll());
        }

        return http.build();
    }

    private SimpleUrlAuthenticationSuccessHandler loginSuccessHandler() {
        SimpleUrlAuthenticationSuccessHandler handler = new SimpleUrlAuthenticationSuccessHandler() {
            @Override
            protected String determineTargetUrl(HttpServletRequest request, HttpServletResponse response) {
                return "/" + LangPath.extractLangOrDefault(request.getRequestURI());
            }
        };
        handler.setAlwaysUseDefaultTargetUrl(false);
        return handler;
    }

    private SimpleUrlAuthenticationFailureHandler loginFailureHandler() {
        return new SimpleUrlAuthenticationFailureHandler() {
            @Override
            public void onAuthenticationFailure(HttpServletRequest request,
                                                 HttpServletResponse response,
                                                 AuthenticationException exception) throws IOException {
                String lang = LangPath.extractLangOrDefault(request.getRequestURI());
                getRedirectStrategy().sendRedirect(request, response, "/" + lang + "/login?error");
            }
        };
    }

    /** Bağlı bir Google hesabıyla giriş: akışın başladığı dilin anasayfasına. */
    private AuthenticationSuccessHandler googleSuccessHandler() {
        RedirectStrategy redirectStrategy = new DefaultRedirectStrategy();
        return (request, response, authentication) -> {
            String lang = GoogleSignInSession.lang(request);
            GoogleSignInSession.clear(request);
            redirectStrategy.sendRedirect(request, response, "/" + lang);
        };
    }

    /**
     * Google girişi tamamlanmadı. Bağlı hesabı olmayan doğrulanmış bir kimlik hata DEĞİL
     * ({@link PendingGoogleSignInException}): session'a konup koşul onayı/hesap bağlama
     * adımına gidilir. Gerisi (kullanıcının izin vermemesi, doğrulanmamış e-posta, geçersiz
     * state/token, süresi dolmuş istek) login sayfasında dile göre bir hata olur. Yalnızca
     * OAuth2 hata KODU loglanır -- token ya da açıklama metni asla.
     */
    private AuthenticationFailureHandler googleFailureHandler() {
        RedirectStrategy redirectStrategy = new DefaultRedirectStrategy();
        return (request, response, exception) -> {
            String lang = GoogleSignInSession.lang(request);
            if (exception instanceof PendingGoogleSignInException pending) {
                // Spring session ID'yi ve CSRF token'ını yalnızca BAŞARILI girişte yeniler, bu
                // yol ise bir failure: doğrulanmış kimlik akıştan önce bilinen (sabitlenmiş) bir
                // ID'de ya da token'la kalmasın. Yeni token bir sonraki sayfada üretilir.
                request.getSession();
                request.changeSessionId();
                csrfTokenRepository.saveToken(null, request, response);
                GoogleSignInSession.storePending(request, pending.getPending());
                redirectStrategy.sendRedirect(request, response, "/" + lang + "/login/google/complete");
                return;
            }

            String errorCode = exception instanceof OAuth2AuthenticationException oauth2
                    ? oauth2.getError().getErrorCode()
                    : exception.getClass().getSimpleName();
            log.info("Google sign-in did not complete: {}", errorCode);

            GoogleSignInSession.clear(request);
            redirectStrategy.sendRedirect(request, response, "/" + lang + "/login?error=" + googleLoginError(errorCode));
        };
    }

    /**
     * Google'ın/uygulamanın hata kodunu login sayfasındaki {@code ?error=} değerine çevirir.
     * ADMIN reddi bilerek genel "bağlanamıyor" koduna düşer -- rol kullanıcıya söylenmez.
     */
    static String googleLoginError(String errorCode) {
        return switch (errorCode) {
            case "access_denied" -> "google_cancelled";
            case GoogleOidcUserService.EMAIL_NOT_VERIFIED -> "google_email_not_verified";
            case GoogleOidcUserService.ADMIN_NOT_ALLOWED -> "google_link_unavailable";
            default -> "google_failed";
        };
    }

    private SimpleUrlLogoutSuccessHandler logoutSuccessHandler() {
        return new SimpleUrlLogoutSuccessHandler() {
            @Override
            protected String determineTargetUrl(HttpServletRequest request, HttpServletResponse response) {
                return "/" + LangPath.extractLangOrDefault(request.getRequestURI());
            }
        };
    }

    private static boolean wantsJson(HttpServletRequest request) {
        String accept = request.getHeader(HttpHeaders.ACCEPT);
        return accept != null && accept.contains(MediaType.APPLICATION_JSON_VALUE);
    }
}
