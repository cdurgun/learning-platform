-- introduction-to-generics dersinin TypeSafetyCompileTimeCheckExample.java örneği isimleri
-- parametresiz toUpperCase() ile yazdırıyordu; bu çağrı JVM'in varsayılan locale'ini kullanır ve
-- Türkçe locale'de "Alice" -> "ALİCE" verir (İngilizce'de "ALICE"). Dil bağımsız örneklerde
-- çıktı varsayılan locale'e bağlı olmamalı: çağrı toUpperCase(Locale.ROOT) yapıldı ve
-- java.util.Locale import'u eklendi. Çıktı İngilizce locale'de değişmedi ("ALICE", "BOB"),
-- Türkçe locale'de artık aynı. Örneğin henüz "Beklenen Çıktı" paneli yok; ders metinleri (.md)
-- değişmedi. Sayfada görünen örnek kodu değiştiği ve örnek dosyası iki dilin ortak kaynağı
-- olduğu için (bkz. CLAUDE.md, updated_at kuralı) dersin hem TR hem EN çevirisi ilerler:
-- toplam iki satır.
--
-- Tarih açık bir değerdir, migration'ın uygulandığı gün değil. Slug + dil ile anahtarlanır,
-- ortama özgü id kullanılmaz. updated_at < hedef koşulu tarihi asla geri almaz ve tekrar
-- çalıştırıldığında hiçbir satırı değiştirmez.
UPDATE topic_translation tt
SET updated_at = DATE '2026-11-06'
FROM topic t
WHERE tt.topic_id = t.id
  AND t.slug = 'introduction-to-generics'
  AND tt.language IN ('tr', 'en')
  AND tt.updated_at < DATE '2026-11-06';
