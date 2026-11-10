-- Exceptions dalgasının kalan iki kabul adayı için iki dersin sayfasında artık "Beklenen Çıktı"
-- paneli var: gömdükleri örneğin yanına, gerçek ve izole bir çalıştırmadan alınıp insan
-- incelemesinden geçen .out dosyası eklendi (examples/{slug}/{Ad}.out, bkz.
-- scripts/example-outputs/manifest.tsv):
--   custom-exceptions                   CustomExceptionHierarchyExample
--   exception-handling-best-practices   CatchOrderAndSpecificityExample
-- Sayfada görünen örnek içeriği değiştiği ve örnek dosyaları iki dilin ortak kaynağı olduğu
-- için (bkz. CLAUDE.md, updated_at kuralı) her dersin hem TR hem EN çevirisi ilerler: toplam
-- dört satır. Ders metinleri (.md) ve .java dosyaları değişmedi; başka hiçbir ders etkilenmez.
-- published_at değişmez.
--
-- Tarih açık bir değerdir, migration'ın uygulandığı gün değil. Slug + dil ile anahtarlanır,
-- ortama özgü id kullanılmaz. updated_at < hedef koşulu tarihi asla geri almaz ve tekrar
-- çalıştırıldığında hiçbir satırı değiştirmez.
UPDATE topic_translation tt
SET updated_at = DATE '2026-11-10'
FROM topic t
WHERE tt.topic_id = t.id
  AND t.slug IN ('custom-exceptions', 'exception-handling-best-practices')
  AND tt.language IN ('tr', 'en')
  AND tt.updated_at < DATE '2026-11-10';
