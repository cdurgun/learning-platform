-- Generics dalgasının altı dersinin sayfasında artık "Beklenen Çıktı" panelleri var: gömdükleri
-- 24 örneğin yanına, gerçek ve izole bir çalıştırmadan alınıp insan incelemesinden geçen .out
-- dosyaları eklendi (examples/{slug}/{Ad}.out, bkz. scripts/example-outputs/manifest.tsv):
--   introduction-to-generics             GenericBoxClassExample, GenericPairClassExample,
--                                        TypeSafetyCompileTimeCheckExample
--   generic-methods                      GenericMethodBasicsExample,
--                                        MultipleTypeParametersMethodExample, TypeInferenceExample,
--                                        GenericMethodInGenericClassExample, PracticalArraySwapExample
--   bounded-type-parameters              UnboundedMethodCallLimitationExample, UpperBoundedSumExample,
--                                        MultipleBoundsExample, BoundedGenericClassExample,
--                                        PracticalMaxFinderExample
--   wildcards                            WildcardMotivationExample, UnboundedWildcardExample,
--                                        UpperBoundedWildcardProducerExample,
--                                        LowerBoundedWildcardConsumerExample, PecsCopyExample
--   generics-with-collections            CollectionTypeSafetyExample, ListInvarianceExample
--   type-erasure-and-generic-limitations TypeErasureRuntimeInspectionExample,
--                                        GenericMethodConstructionWorkaroundExample,
--                                        GenericArrayWorkaroundExample, StaticMembersAndGenericsExample
-- Sayfada görünen örnek içeriği değiştiği ve örnek dosyaları iki dilin ortak kaynağı olduğu
-- için (bkz. CLAUDE.md, updated_at kuralı) her dersin hem TR hem EN çevirisi ilerler: toplam
-- on iki satır. Ders metinleri (.md) ve .java dosyaları değişmedi; başka hiçbir ders etkilenmez.
-- published_at değişmez.
--
-- Tarih açık bir değerdir, migration'ın uygulandığı gün değil. Slug + dil ile anahtarlanır,
-- ortama özgü id kullanılmaz. updated_at < hedef koşulu tarihi asla geri almaz ve tekrar
-- çalıştırıldığında hiçbir satırı değiştirmez.
UPDATE topic_translation tt
SET updated_at = DATE '2026-11-07'
FROM topic t
WHERE tt.topic_id = t.id
  AND t.slug IN ('introduction-to-generics', 'generic-methods', 'bounded-type-parameters',
                 'wildcards', 'generics-with-collections', 'type-erasure-and-generic-limitations')
  AND tt.language IN ('tr', 'en')
  AND tt.updated_at < DATE '2026-11-07';
