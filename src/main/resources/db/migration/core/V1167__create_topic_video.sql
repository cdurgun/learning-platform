-- Bir derse ait bir veya birden fazla YouTube videosunu sırasıyla tutan tablo (bölüm seçicili
-- lite YouTube facade + çoklu VideoObject JSON-LD).
--
-- language:
--   NULL       -> ortak video; dersin yayında olan tüm dillerinde (/en ve /tr) gösterilir
--                 (ör. İngilizce anlatımlı, Türkçe altyazıyla izlenebilen videolar).
--   'en' / 'tr' -> yalnızca ilgili dildeki ders sayfasında gösterilir. Bir ders için o dile özel
--                 satır(lar) varsa uygulama o dile özel listeyi, yoksa ortak (NULL) listeyi seçer.
--
-- audio_language:
--   Videonun gerçek konuşma dili ('en' veya 'tr'). VideoObject JSON-LD içindeki inLanguage alanı
--   sayfa dilinden değil doğrudan bu kolondan beslenir; sayfa dili ile audio_language farklıysa
--   (ör. /tr sayfasında İngilizce video) arayüzde altyazı bilgisi gösterilir ve oynatıcı altyazı
--   açık olarak başlatılır.
--
-- Not: V1166'da topic_translation üzerine eklenen boş youtube_video_id / youtube_upload_date
-- kolonları, Railway rolling deploy geçişi sırasında eski uygulama örneği SELECT hatası almasın
-- diye veritabanında pasif (nullable) bırakılmıştır; uygulama artık yalnızca topic_video okur.
CREATE TABLE topic_video (
    id               BIGSERIAL    PRIMARY KEY,
    topic_id         BIGINT       NOT NULL REFERENCES topic(id) ON DELETE CASCADE,
    language         VARCHAR(5)   CHECK (language IS NULL OR language IN ('en', 'tr')),
    position         INTEGER      NOT NULL CHECK (position >= 1),
    youtube_video_id VARCHAR(20)  NOT NULL CHECK (youtube_video_id ~ '^[A-Za-z0-9_-]{11}$'),
    title            VARCHAR(200) NOT NULL,
    audio_language   VARCHAR(5)   NOT NULL DEFAULT 'en' CHECK (audio_language IN ('en', 'tr')),
    upload_date      DATE         NOT NULL
);

CREATE UNIQUE INDEX uq_topic_video_scope_position
    ON topic_video (topic_id, COALESCE(language, '*'), position);

CREATE UNIQUE INDEX uq_topic_video_scope_youtube_id
    ON topic_video (topic_id, COALESCE(language, '*'), youtube_video_id);
