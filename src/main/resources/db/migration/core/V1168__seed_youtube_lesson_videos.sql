-- @LearnForgeXAcademy YouTube kanalında yayında olan ve sitedeki 22 dersle eşleşen 33 uzun
-- videonun bağlantısı. Videolar İngilizce anlatımlıdır (audio_language = 'en') ve Türkçe
-- altyazıyla izlenebildiği için language = NULL (hem /en hem /tr sayfalarında görünür) olarak
-- kaydedilir. Tarihler videoların YouTube'daki gerçek 2026 yayın tarihleridir.
--
-- LEFT JOIN + topic_id NOT NULL: listedeki herhangi bir slug topic tablosunda bulunamazsa
-- satır sessizce atlanmaz, NOT NULL kısıtıyla tüm migration geri alınır.
INSERT INTO topic_video (topic_id, language, position, youtube_video_id, title, audio_language, upload_date)
SELECT t.id, NULL, v.position, v.youtube_video_id, v.title, 'en', v.upload_date
FROM (VALUES
    ('enum',                                 1, '6Cn-nSf7kR0', 'Enums Explained',                        DATE '2026-10-12'),
    ('enum',                                 2, 'CE1xk_Xs6n0', 'Enum Methods',                           DATE '2026-10-12'),
    ('enum',                                 3, 'qiDB13sVoRI', 'EnumSet, EnumMap',                       DATE '2026-10-12'),

    ('optional',                             1, 'WE9-stZ-TTI', 'orElse vs orElseGet',                    DATE '2026-10-12'),
    ('optional',                             2, 'IIvljxIwUCk', 'map vs flatMap',                         DATE '2026-10-12'),

    ('records',                              1, 'j7bJIRghiS0', 'Record vs Class',                        DATE '2026-10-13'),
    ('records',                              2, 'tdWKlzF_jAI', 'Components, Immutability',               DATE '2026-10-13'),
    ('records',                              3, '9qZru0EnR9I', 'Compact Constructors',                   DATE '2026-10-13'),
    ('records',                              4, 'hMqROh178ls', 'Best Practices',                         DATE '2026-10-13'),

    ('lambda-expressions',                   1, 'En8d2oEvq1E', 'Syntax',                                 DATE '2026-10-14'),
    ('lambda-expressions',                   2, 'S5NeMYJ68-0', 'Effectively Final, this',                DATE '2026-10-14'),

    ('built-in-functional-interfaces',       1, 'YPKAwI44GIw', 'Predicate, Function, Consumer, Supplier', DATE '2026-10-15'),
    ('built-in-functional-interfaces',       2, '8XS8MRS_-LQ', 'Method References',                      DATE '2026-10-15'),

    ('stream-fundamentals',                  1, 'efwfeGxxBOQ', 'filter, map, flatMap',                   DATE '2026-10-17'),
    ('stream-fundamentals',                  2, 'L83I2IQ8kJw', 'sorted, limit, Lazy',                    DATE '2026-10-19'),

    ('collectors',                           1, 'dAKY6O4L0HQ', 'groupingBy, joining',                    DATE '2026-10-19'),
    ('collectors',                           2, 'xmQSxxewz64', 'partitioningBy, toMap',                  DATE '2026-10-19'),

    ('primitive-parallel-streams',           1, 'bbCAeX-ZbEA', 'IntStream',                              DATE '2026-10-19'),
    ('primitive-parallel-streams',           2, '6vMXfN95Mhg', 'Parallel Streams',                       DATE '2026-10-19'),

    ('introduction-to-generics',             1, '2H-KklMhUws', 'Generics Explained',                     DATE '2026-10-23'),
    ('generic-methods',                      1, 'PTAfOX3B0ig', 'Generic Methods',                        DATE '2026-10-24'),
    ('bounded-type-parameters',              1, 'eR0krHmR6Go', 'Bounded Types',                          DATE '2026-10-25'),
    ('wildcards',                            1, '2F7qPfTV4So', 'Wildcards, PECS',                        DATE '2026-10-26'),
    ('generics-with-collections',            1, 'KWHhRzxuU-o', 'Generic Collections',                    DATE '2026-10-26'),
    ('type-erasure-and-generic-limitations', 1, 'Ue4pUPz4ErU', 'Type Erasure',                           DATE '2026-10-26'),

    ('introduction-to-exceptions',           1, 'PeMGWug2QIk', 'What Is an Exception',                   DATE '2026-11-01'),
    ('try-catch-finally',                    1, '-VnvjIQDu7Y', 'try, catch, finally',                    DATE '2026-11-03'),
    ('exception-hierarchy',                  1, 'Z71ldEP5lqw', 'Exception Hierarchy',                    DATE '2026-11-04'),
    ('checked-vs-unchecked-exceptions',      1, '7sXa5FGjEko', 'Checked vs Unchecked',                   DATE '2026-11-06'),
    ('throw-and-throws',                     1, 'RKEWt-9DZ6w', 'throw vs throws',                        DATE '2026-11-08'),
    ('custom-exceptions',                    1, 'U9Dhj4vdEP0', 'Custom Exceptions',                      DATE '2026-11-12'),

    ('wrapper-classes',                      1, 'mQZKDQsmqoE', 'Wrapper Classes',                        DATE '2026-12-08'),
    ('dependency-injection',                 1, 'BJMCzX9V-5A', 'DI & IoC',                               DATE '2026-12-17')
) AS v(slug, position, youtube_video_id, title, upload_date)
LEFT JOIN topic t ON t.slug = v.slug;

-- Ders sayfalarına görünür video oynatıcı ve VideoObject yapılandırılmış verisi eklendiği için
-- bu 22 dersin EN ve TR çevirilerinde updated_at ilerletilir (sitemap.xml <lastmod> ve sayfa
-- üzerindeki "Son güncelleme" alanı güncellenir). published_at değişmez.
UPDATE topic_translation tt
SET updated_at = DATE '2026-12-29'
FROM topic t
WHERE tt.topic_id = t.id
  AND t.slug IN (
      'enum',
      'optional',
      'records',
      'lambda-expressions',
      'built-in-functional-interfaces',
      'stream-fundamentals',
      'collectors',
      'primitive-parallel-streams',
      'introduction-to-generics',
      'generic-methods',
      'bounded-type-parameters',
      'wildcards',
      'generics-with-collections',
      'type-erasure-and-generic-limitations',
      'introduction-to-exceptions',
      'try-catch-finally',
      'exception-hierarchy',
      'checked-vs-unchecked-exceptions',
      'throw-and-throws',
      'custom-exceptions',
      'wrapper-classes',
      'dependency-injection'
  )
  AND tt.language IN ('tr', 'en')
  AND tt.updated_at < DATE '2026-12-29';
