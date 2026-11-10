-- Stream / Functional dalgasının beş dersinin sayfasında artık "Beklenen Çıktı" panelleri var:
-- gömdükleri 16 örneğin yanına, gerçek ve izole bir çalıştırmadan alınıp insan incelemesinden
-- geçen .out dosyaları eklendi (examples/{slug}/{Ad}.out, bkz. scripts/example-outputs/manifest.tsv):
--   lambda-expressions                TargetTypingExample, EffectivelyFinalExample,
--                                     LambdaSyntaxAndReturnExample
--   stream-fundamentals               StreamCreationExample, FlatMapExample, LimitSkipExample
--   terminal-operations               ReduceExample, CountMinMaxExample, ToListToArrayExample
--   optional                          OptionalCreationExample, OrElseExample, IfPresentExample,
--                                     OptionalMapFlatMapExample, OptionalFilterExample
--   built-in-functional-interfaces    PredicateExample, MethodReferenceExample
-- Sayfada görünen örnek içeriği değiştiği ve örnek dosyaları iki dilin ortak kaynağı olduğu
-- için (bkz. CLAUDE.md, updated_at kuralı) her dersin hem TR hem EN çevirisi ilerler: toplam
-- on satır. Ders metinleri (.md) ve .java dosyaları değişmedi; başka hiçbir ders etkilenmez.
-- published_at değişmez.
--
-- Tarih açık bir değerdir, migration'ın uygulandığı gün değil. Slug + dil ile anahtarlanır,
-- ortama özgü id kullanılmaz. updated_at < hedef koşulu tarihi asla geri almaz ve tekrar
-- çalıştırıldığında hiçbir satırı değiştirmez.
UPDATE topic_translation tt
SET updated_at = DATE '2026-11-10'
FROM topic t
WHERE tt.topic_id = t.id
  AND t.slug IN ('lambda-expressions', 'stream-fundamentals', 'terminal-operations',
                 'optional', 'built-in-functional-interfaces')
  AND tt.language IN ('tr', 'en')
  AND tt.updated_at < DATE '2026-11-10';
