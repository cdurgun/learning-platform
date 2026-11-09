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
 * abstract-class/V1162'nin yalnızca "Beklenen Çıktı" panelleri eklenen dört OOP dersinin
 * (abstract-class, inheritance, interface, polymorphism) TR+EN çevirilerini (sekiz satır)
 * ilerlettiğini doğrular. Migration zaten uygulanmış olduğundan sekiz satır önce V1162
 * öncesindeki değerlerine geri çekilir ve gerçek V1162 SQL dosyası yeniden çalıştırılır.
 * Sınıf düzeyindeki {@code @Transactional} -- tüm değişiklikler test sonunda geri alınır; geri
 * alma davranışı ayrıca {@link #theWholeRunIsRolledBackAndLeavesTheDatabaseUntouched()} ile sınanır.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class OopExpectedOutputUpdatedAtMigrationTest {

    private static final String TARGET_DATE = "2026-11-09";
    private static final Set<String> TARGET_SLUGS = Set.of(
            "abstract-class", "inheritance", "interface", "polymorphism");

    /** published_at (V1137, git'teki ilk commit tarihi); migration'ın dokunmaması gereken kolon. */
    private static final Map<String, String> PUBLISHED_AT = Map.of(
            "abstract-class", "2026-08-10",
            "inheritance", "2026-08-10",
            "interface", "2026-08-09",
            "polymorphism", "2026-08-10");

    /** V1162 öncesindeki updated_at: bu dört dersi sonradan değiştiren başka bir migration yok. */
    private static final Map<String, String> PREVIOUS_UPDATED_AT = Map.of(
            "abstract-class", "2026-08-10",
            "inheritance", "2026-08-10",
            "interface", "2026-08-09",
            "polymorphism", "2026-08-10");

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
                "db/migration/abstract-class/V1162__advance_updated_at_for_oop_expected_outputs.sql")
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
    void theEightTargetTranslationsCarryTheNewDate() {
        assertThat(allDates()).filteredOn(targeted()).containsExactlyInAnyOrderElementsOf(expectedTargetRows());
    }

    @Test
    void migrationTouchesExactlyTheEightTargetRowsAndIsIdempotent() throws IOException {
        restorePreviousDates();
        List<String> before = allDates();
        assertThat(before).filteredOn(targeted()).hasSize(8);
        // Geri çekilen satırlar gerçekten V1162 öncesi durumda: published_at aynı, updated_at eski.
        assertThat(before).filteredOn(targeted())
                .allSatisfy(row -> assertThat(row).doesNotEndWith("|" + TARGET_DATE));

        assertThat(jdbcTemplate.update(migrationSql())).isEqualTo(8);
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
        setUpdatedAt("interface", "en", "2026-11-10");

        assertThat(jdbcTemplate.update(migrationSql())).isEqualTo(7);

        assertThat(allDates()).filteredOn(targeted())
                .contains("interface|en|" + PUBLISHED_AT.get("interface") + "|2026-11-10",
                        "interface|tr|" + PUBLISHED_AT.get("interface") + "|" + TARGET_DATE)
                .filteredOn(row -> !row.startsWith("interface|en|"))
                .hasSize(7)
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
     * Gerçek V1162 SQL'inin bir işlem içinde çalıştığı ve işlem geri alındığında hiçbir iz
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
                assertThat(jdbcTemplate.update(migrationSql())).isEqualTo(8);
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
