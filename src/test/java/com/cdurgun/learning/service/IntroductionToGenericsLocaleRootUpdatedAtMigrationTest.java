package com.cdurgun.learning.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * introduction-to-generics/V1160'ın yalnızca TypeSafetyCompileTimeCheckExample'ı
 * toUpperCase(Locale.ROOT)'a geçirilen introduction-to-generics dersinin TR+EN çevirilerini (iki
 * satır) ilerlettiğini doğrular. Migration zaten uygulanmış olduğundan iki satır önce V1160
 * öncesindeki değerlerine geri çekilir ve gerçek V1160 SQL dosyası yeniden çalıştırılır.
 * {@code @Transactional} -- tüm değişiklikler test sonunda geri alınır.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class IntroductionToGenericsLocaleRootUpdatedAtMigrationTest {

    private static final String SLUG = "introduction-to-generics";
    private static final String TARGET_DATE = "2026-11-06";
    private static final String PUBLISHED_AT = "2026-08-24";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    /** slug|dil|published_at|updated_at, tüm çeviriler. */
    private List<String> allDates() {
        return jdbcTemplate.queryForList("""
                SELECT t.slug || '|' || tt.language || '|' || tt.published_at || '|' || tt.updated_at
                FROM topic_translation tt JOIN topic t ON t.id = tt.topic_id
                ORDER BY t.slug, tt.language
                """, String.class);
    }

    private static Predicate<String> targeted() {
        return row -> row.startsWith(SLUG + "|");
    }

    private static String migrationSql() throws IOException {
        return new ClassPathResource(
                "db/migration/introduction-to-generics/V1160__advance_updated_at_for_type_safety_example_locale_root.sql")
                .getContentAsString(StandardCharsets.UTF_8);
    }

    private void setUpdatedAt(String language, String date) {
        jdbcTemplate.update("""
                UPDATE topic_translation SET updated_at = CAST(? AS DATE)
                WHERE topic_id = (SELECT id FROM topic WHERE slug = ?) AND language = ?
                """, date, SLUG, language);
    }

    @Test
    void theTwoTargetTranslationsCarryTheNewDate() {
        // introduction-to-generics daha sonra V1161'le ve en son core/V1168 (YouTube video dersleri) ile ilerledi.
        assertThat(allDates()).filteredOn(targeted())
                .containsExactly(SLUG + "|en|" + PUBLISHED_AT + "|2026-12-29",
                        SLUG + "|tr|" + PUBLISHED_AT + "|2026-12-29");
    }

    @Test
    void migrationTouchesExactlyTheTwoTargetRowsAndIsIdempotent() throws IOException {
        // V1160 öncesindeki değerler: EN 2026-08-24, TR 2026-08-24 (V1137).
        setUpdatedAt("en", PUBLISHED_AT);
        setUpdatedAt("tr", PUBLISHED_AT);
        List<String> before = allDates();

        assertThat(jdbcTemplate.update(migrationSql())).isEqualTo(2);
        assertThat(jdbcTemplate.update(migrationSql())).isZero();

        List<String> after = allDates();
        assertThat(after).hasSameSizeAs(before);
        assertThat(after).filteredOn(targeted().negate())
                .containsExactlyElementsOf(before.stream().filter(targeted().negate()).toList());
        assertThat(after).filteredOn(targeted())
                .containsExactly(SLUG + "|en|" + PUBLISHED_AT + "|" + TARGET_DATE,
                        SLUG + "|tr|" + PUBLISHED_AT + "|" + TARGET_DATE);
    }

    @Test
    void migrationNeverMovesANewerDateBack() throws IOException {
        setUpdatedAt("en", "2026-11-07");
        setUpdatedAt("tr", PUBLISHED_AT);

        assertThat(jdbcTemplate.update(migrationSql())).isEqualTo(1);

        assertThat(allDates()).filteredOn(targeted())
                .containsExactly(SLUG + "|en|" + PUBLISHED_AT + "|2026-11-07",
                        SLUG + "|tr|" + PUBLISHED_AT + "|" + TARGET_DATE);
    }
}
