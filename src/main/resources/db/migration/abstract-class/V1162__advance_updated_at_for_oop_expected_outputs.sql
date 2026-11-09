-- OOP dalgasının dört dersinin sayfasında artık "Beklenen Çıktı" panelleri var: gömdükleri
-- 32 örneğin yanına, gerçek ve izole bir çalıştırmadan alınıp insan incelemesinden geçen .out
-- dosyaları eklendi (examples/{slug}/{Ad}.out, bkz. scripts/example-outputs/manifest.tsv):
--   abstract-class  AbstractMethodExample, ConcreteMethodExample, OverridingAndPolymorphismExample,
--                   AbstractImplementsInterfaceExample, TemplateMethodExample, ReadOnlyListExample,
--                   ReportPipelineDemo
--   inheritance     FirstInheritanceExample, ConstructorChainExample, AccessModifiersExample,
--                   FieldHidingExample, FinalClassAndMethodExample, UpcastingExample,
--                   DowncastingExample, DiamondProblemExample
--   interface       AbstractMethodExample, MultipleInterfaceExample, InterfaceExtendsExample,
--                   DefaultMethodExample, DiamondProblemExample, FunctionalInterfaceExample,
--                   SealedInterfaceExample, ComparableImplementationExample
--   polymorphism    PolymorphismOverviewExample, OverloadResolutionExample,
--                   CovariantReturnTypeExample, PolymorphismVsInheritanceExample, ComparableExample,
--                   InstanceofDesignExample, CollectionPolymorphismExample,
--                   RealWorldPolymorphismExample, NotificationSenderDemo
-- Sayfada görünen örnek içeriği değiştiği ve örnek dosyaları iki dilin ortak kaynağı olduğu
-- için (bkz. CLAUDE.md, updated_at kuralı) her dersin hem TR hem EN çevirisi ilerler: toplam
-- sekiz satır. Ders metinleri (.md) ve .java dosyaları değişmedi; başka hiçbir ders etkilenmez.
-- published_at değişmez.
--
-- Tarih açık bir değerdir, migration'ın uygulandığı gün değil. Slug + dil ile anahtarlanır,
-- ortama özgü id kullanılmaz. updated_at < hedef koşulu tarihi asla geri almaz ve tekrar
-- çalıştırıldığında hiçbir satırı değiştirmez.
UPDATE topic_translation tt
SET updated_at = DATE '2026-11-09'
FROM topic t
WHERE tt.topic_id = t.id
  AND t.slug IN ('abstract-class', 'inheritance', 'interface', 'polymorphism')
  AND tt.language IN ('tr', 'en')
  AND tt.updated_at < DATE '2026-11-09';
