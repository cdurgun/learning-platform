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
 * exception-hierarchy/V1163'ün yalnızca "Beklenen Çıktı" panelleri eklenen üç Exceptions dersinin
 * (exception-hierarchy, checked-vs-unchecked-exceptions, exception-handling-best-practices)
 * TR+EN çevirilerini (altı satır) ilerlettiğini doğrular. Migration zaten uygulanmış olduğundan
 * altı satır önce V1163 öncesindeki değerlerine geri çekilir ve gerçek V1163 SQL dosyası yeniden
 * çalıştırılır.
 * Sınıf düzeyindeki {@code @Transactional} -- tüm değişiklikler test sonunda geri alınır; geri
 * alma davranışı ayrıca {@link #theWholeRunIsRolledBackAndLeavesTheDatabaseUntouched()} ile sınanır.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ExceptionsExpectedOutputUpdatedAtMigrationTest {

    private static final String TARGET_DATE = "2026-11-09";
    private static final Set<String> TARGET_SLUGS = Set.of(
            "exception-hierarchy", "checked-vs-unchecked-exceptions", "exception-handling-best-practices");

    /** published_at (V1137, git'teki ilk commit tarihi); migration'ın dokunmaması gereken kolon. */
    private static final Map<String, String> PUBLISHED_AT = Map.of(
            "exception-hierarchy", "2026-08-23",
            "checked-vs-unchecked-exceptions", "2026-08-23",
            "exception-handling-best-practices", "2026-08-23");

    /** V1163 öncesindeki updated_at (V1137: published_at ile aynı): bu üç dersi sonradan değiştiren başka bir migration yok. */
    private static final Map<String, String> PREVIOUS_UPDATED_AT = Map.of(
            "exception-hierarchy", "2026-08-23",
            "checked-vs-unchecked-exceptions", "2026-08-23",
            "exception-handling-best-practices", "2026-08-23");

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
                "db/migration/exception-hierarchy/V1163__advance_updated_at_for_exceptions_expected_outputs.sql")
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
                        .map(language -> slug + "|" + language + "|" + PUBLISHED_AT.get(slug) + "|" + TARGET_DATE))
                .toList();
    }

    @Test
    void theSixTargetTranslationsCarryTheNewDate() {
        // exception-handling-best-practices sonradan custom-exceptions/V1165 ile 2026-11-10'a,
        // exception-hierarchy ve checked-vs-unchecked-exceptions ise core/V1168 (YouTube video dersleri)
        // ile 2026-12-29'a ilerletildi. V1163 SQL'ini yeniden çalıştıran diğer testler TARGET_DATE'i korur.
        List<String> expected = expectedTargetRows().stream()
                .map(row -> row.startsWith("exception-handling-best-practices|")
                        ? row.substring(0, row.lastIndexOf('|') + 1) + "2026-11-10"
                        : row.substring(0, row.lastIndexOf('|') + 1) + "2026-12-29")
                .toList();
        assertThat(allDates()).filteredOn(targeted()).containsExactlyInAnyOrderElementsOf(expected);
    }

    @Test
    void migrationTouchesExactlyTheSixTargetRowsAndIsIdempotent() throws IOException {
        restorePreviousDates();
        List<String> before = allDates();
        assertThat(before).filteredOn(targeted()).hasSize(6);
        // Geri çekilen satırlar gerçekten V1163 öncesi durumda: published_at aynı, updated_at eski.
        assertThat(before).filteredOn(targeted())
                .allSatisfy(row -> assertThat(row).doesNotEndWith("|" + TARGET_DATE));

        assertThat(jdbcTemplate.update(migrationSql())).isEqualTo(6);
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
        setUpdatedAt("exception-hierarchy", "en", "2026-11-10");

        assertThat(jdbcTemplate.update(migrationSql())).isEqualTo(5);

        assertThat(allDates()).filteredOn(targeted())
                .contains("exception-hierarchy|en|" + PUBLISHED_AT.get("exception-hierarchy") + "|2026-11-10",
                        "exception-hierarchy|tr|" + PUBLISHED_AT.get("exception-hierarchy") + "|" + TARGET_DATE)
                .filteredOn(row -> !row.startsWith("exception-hierarchy|en|"))
                .hasSize(5)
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
     * Gerçek V1163 SQL'inin bir işlem içinde çalıştığı ve işlem geri alındığında hiçbir iz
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
                assertThat(jdbcTemplate.update(migrationSql())).isEqualTo(6);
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
