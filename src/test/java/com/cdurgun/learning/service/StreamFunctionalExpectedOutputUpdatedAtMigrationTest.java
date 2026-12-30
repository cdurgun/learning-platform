package com.cdurgun.learning.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * functional-interfaces-streams/V1164'ün yalnızca "Beklenen Çıktı" panelleri eklenen beş Stream /
 * Functional dersinin (lambda-expressions, stream-fundamentals, terminal-operations, optional,
 * built-in-functional-interfaces) TR+EN çevirilerini (on satır) ilerlettiğini doğrular. Migration
 * zaten uygulanmış olduğundan on satır önce V1164 öncesindeki değerlerine geri çekilir ve gerçek
 * V1164 SQL dosyası yeniden çalıştırılır. Bu derslerin önceki updated_at değerleri satır başınadır
 * (dil bazında farklı olabilir), bu yüzden slug|dil anahtarlı bir harita kullanılır.
 * Sınıf düzeyindeki {@code @Transactional} -- tüm değişiklikler test sonunda geri alınır; geri
 * alma davranışı ayrıca {@link #theWholeRunIsRolledBackAndLeavesTheDatabaseUntouched()} ile sınanır.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class StreamFunctionalExpectedOutputUpdatedAtMigrationTest {

    private static final String TARGET_DATE = "2026-11-10";
    private static final Set<String> TARGET_SLUGS = Set.of(
            "lambda-expressions", "stream-fundamentals", "terminal-operations",
            "optional", "built-in-functional-interfaces");

    /** published_at (V1137, git'teki ilk commit tarihi); migration'ın dokunmaması gereken kolon. */
    private static final Map<String, String> PUBLISHED_AT = Map.of(
            "lambda-expressions", "2026-08-17",
            "stream-fundamentals", "2026-08-17",
            "terminal-operations", "2026-08-17",
            "optional", "2026-08-17",
            "built-in-functional-interfaces", "2026-08-17");

    /** V1164 öncesindeki updated_at, "slug|dil" anahtarlı (V1137 + sonraki ders migration'ları). */
    private static final Map<String, String> PREVIOUS_UPDATED_AT = Map.ofEntries(
            Map.entry("lambda-expressions|en", "2026-08-17"),
            Map.entry("lambda-expressions|tr", "2026-10-06"),
            Map.entry("stream-fundamentals|en", "2026-08-17"),
            Map.entry("stream-fundamentals|tr", "2026-08-17"),
            Map.entry("terminal-operations|en", "2026-11-05"),
            Map.entry("terminal-operations|tr", "2026-11-05"),
            Map.entry("optional|en", "2026-08-17"),
            Map.entry("optional|tr", "2026-08-17"),
            Map.entry("built-in-functional-interfaces|en", "2026-10-18"),
            Map.entry("built-in-functional-interfaces|tr", "2026-10-18"));

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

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
                "db/migration/functional-interfaces-streams/V1164__advance_updated_at_for_stream_functional_expected_outputs.sql")
                .getContentAsString(StandardCharsets.UTF_8);
    }

    private void setUpdatedAt(String slug, String language, String date) {
        jdbcTemplate.update("""
                UPDATE topic_translation SET updated_at = CAST(? AS DATE)
                WHERE topic_id = (SELECT id FROM topic WHERE slug = ?) AND language = ?
                """, date, slug, language);
    }

    private void restorePreviousDates() {
        PREVIOUS_UPDATED_AT.forEach((key, date) -> {
            String[] parts = key.split("\\|");
            setUpdatedAt(parts[0], parts[1], date);
        });
    }

    private static List<String> expectedTargetRows() {
        return TARGET_SLUGS.stream().sorted()
                .flatMap(slug -> List.of("en", "tr").stream()
                        .map(language -> slug + "|" + language + "|" + PUBLISHED_AT.get(slug) + "|" + TARGET_DATE))
                .toList();
    }

    @Test
    void theTenTargetTranslationsCarryTheNewDate() {
        // Dört ders (built-in-functional-interfaces, lambda-expressions, optional, stream-fundamentals)
        // sonradan core/V1168 (YouTube video dersleri) ile 2026-12-29'a ilerletildi; terminal-operations
        // V1164 tarihinde kalır.
        List<String> expected = expectedTargetRows().stream()
                .map(row -> row.startsWith("terminal-operations|")
                        ? row
                        : row.substring(0, row.lastIndexOf('|') + 1) + "2026-12-29")
                .toList();
        assertThat(allDates()).filteredOn(targeted()).containsExactlyInAnyOrderElementsOf(expected);
    }

    @Test
    void migrationTouchesExactlyTheTenTargetRowsAndIsIdempotent() throws IOException {
        restorePreviousDates();
        List<String> before = allDates();
        assertThat(before).filteredOn(targeted()).hasSize(10);
        // Geri çekilen satırlar gerçekten V1164 öncesi durumda: published_at aynı, updated_at eski.
        assertThat(before).filteredOn(targeted())
                .allSatisfy(row -> assertThat(row).doesNotEndWith("|" + TARGET_DATE));

        assertThat(jdbcTemplate.update(migrationSql())).isEqualTo(10);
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
        setUpdatedAt("optional", "en", "2026-11-11");

        assertThat(jdbcTemplate.update(migrationSql())).isEqualTo(9);

        assertThat(allDates()).filteredOn(targeted())
                .contains("optional|en|" + PUBLISHED_AT.get("optional") + "|2026-11-11",
                        "optional|tr|" + PUBLISHED_AT.get("optional") + "|" + TARGET_DATE)
                .filteredOn(row -> !row.startsWith("optional|en|"))
                .hasSize(9)
                .allSatisfy(row -> assertThat(row).endsWith("|" + TARGET_DATE));
    }

    @Test
    void publishedAtIsNeverChanged() throws IOException {
        restorePreviousDates();

        jdbcTemplate.update(migrationSql());

        assertThat(allDates()).filteredOn(targeted())
                .allSatisfy(row -> {
                    String[] parts = row.split("\\|");
                    assertThat(parts[2]).isEqualTo(PUBLISHED_AT.get(parts[0]));
                });
    }

    /**
     * Gerçek V1164 SQL'inin bir işlem içinde çalıştığı ve işlem geri alındığında hiçbir iz
     * bırakmadığı: önce/sonra tüm tablonun anlık görüntüsü birebir aynıdır. İşlemi test
     * çerçevesi değil bu test kendisi yönetir, bu yüzden sınıf düzeyindeki işlem kapatılır.
     */
    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void theWholeRunIsRolledBackAndLeavesTheDatabaseUntouched() {
        List<String> snapshotBefore = allDates();

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            restorePreviousDates();
            try {
                assertThat(jdbcTemplate.update(migrationSql())).isEqualTo(10);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            assertThat(allDates()).filteredOn(targeted())
                    .containsExactlyInAnyOrderElementsOf(expectedTargetRows());
            status.setRollbackOnly();
        });

        assertThat(allDates()).isEqualTo(snapshotBefore);
    }
}
