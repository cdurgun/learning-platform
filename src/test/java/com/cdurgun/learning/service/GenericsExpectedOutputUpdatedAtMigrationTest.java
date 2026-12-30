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
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * introduction-to-generics/V1161'in yalnızca "Beklenen Çıktı" panelleri eklenen altı generics
 * dersinin TR+EN çevirilerini (on iki satır) ilerlettiğini doğrular. Migration zaten uygulanmış
 * olduğundan on iki satır önce V1161 öncesindeki değerlerine geri çekilir ve gerçek V1161 SQL
 * dosyası yeniden çalıştırılır. {@code @Transactional} -- tüm değişiklikler test sonunda geri alınır.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class GenericsExpectedOutputUpdatedAtMigrationTest {

    private static final String TARGET_DATE = "2026-11-07";
    private static final String PUBLISHED_AT = "2026-08-24";
    private static final Set<String> TARGET_SLUGS = Set.of(
            "introduction-to-generics", "generic-methods", "bounded-type-parameters",
            "wildcards", "generics-with-collections", "type-erasure-and-generic-limitations");

    /** V1161 öncesindeki updated_at: V1137 (2026-08-24), V1149 ve V1160 sonrası. */
    private static final Map<String, String> PREVIOUS_UPDATED_AT = Map.of(
            "introduction-to-generics", "2026-11-06",
            "generic-methods", "2026-08-24",
            "bounded-type-parameters", "2026-08-24",
            "wildcards", "2026-08-24",
            "generics-with-collections", "2026-10-25",
            "type-erasure-and-generic-limitations", "2026-08-24");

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
        return row -> TARGET_SLUGS.contains(row.substring(0, row.indexOf('|')));
    }

    private static String migrationSql() throws IOException {
        return new ClassPathResource(
                "db/migration/introduction-to-generics/V1161__advance_updated_at_for_generics_expected_outputs.sql")
                .getContentAsString(StandardCharsets.UTF_8);
    }

    private void setUpdatedAt(String slug, String language, String date) {
        jdbcTemplate.update("""
                UPDATE topic_translation SET updated_at = CAST(? AS DATE)
                WHERE topic_id = (SELECT id FROM topic WHERE slug = ?) AND language = ?
                """, date, slug, language);
    }

    private void restorePreviousDates() {
        PREVIOUS_UPDATED_AT.forEach((slug, date) -> {
            setUpdatedAt(slug, "en", date);
            setUpdatedAt(slug, "tr", date);
        });
    }

    private static List<String> expectedTargetRows() {
        return TARGET_SLUGS.stream().sorted()
                .flatMap(slug -> List.of("en", "tr").stream()
                        .map(language -> slug + "|" + language + "|" + PUBLISHED_AT + "|" + TARGET_DATE))
                .toList();
    }

    @Test
    void theTwelveTargetTranslationsCarryTheNewDate() {
        // Altı generics dersinin tamamı sonradan core/V1168 (YouTube video dersleri) ile 2026-12-29'a ilerletildi.
        List<String> expected = TARGET_SLUGS.stream().sorted()
                .flatMap(slug -> List.of("en", "tr").stream()
                        .map(language -> slug + "|" + language + "|" + PUBLISHED_AT + "|2026-12-29"))
                .toList();
        assertThat(allDates()).filteredOn(targeted()).containsExactlyInAnyOrderElementsOf(expected);
    }

    @Test
    void migrationTouchesExactlyTheTwelveTargetRowsAndIsIdempotent() throws IOException {
        restorePreviousDates();
        List<String> before = allDates();
        assertThat(before).filteredOn(targeted()).hasSize(12);

        assertThat(jdbcTemplate.update(migrationSql())).isEqualTo(12);
        assertThat(jdbcTemplate.update(migrationSql())).isZero();

        List<String> after = allDates();
        assertThat(after).hasSameSizeAs(before);
        // Kapsam dışındaki her çeviri (başka dersler) birebir aynı kalır.
        assertThat(after).filteredOn(targeted().negate())
                .containsExactlyElementsOf(before.stream().filter(targeted().negate()).toList());
        // Hedef satırlarda yalnızca updated_at değişir; published_at aynı kalır.
        assertThat(after).filteredOn(targeted()).containsExactlyInAnyOrderElementsOf(expectedTargetRows());
    }

    @Test
    void migrationNeverMovesANewerDateBack() throws IOException {
        restorePreviousDates();
        setUpdatedAt("wildcards", "en", "2026-11-08");

        assertThat(jdbcTemplate.update(migrationSql())).isEqualTo(11);

        assertThat(allDates()).filteredOn(targeted())
                .contains("wildcards|en|" + PUBLISHED_AT + "|2026-11-08",
                        "wildcards|tr|" + PUBLISHED_AT + "|" + TARGET_DATE)
                .filteredOn(row -> !row.startsWith("wildcards|en|"))
                .hasSize(11)
                .allSatisfy(row -> assertThat(row).endsWith("|" + TARGET_DATE));
    }
}
