-- Ders çevirilerine opsiyonel YouTube video kimliği ve video yayın tarihi (lite YouTube
-- facade + VideoObject JSON-LD). Dil bazlı tutulur: TR ve EN derslerinin ayrı videoları
-- olabilir ya da yalnızca tek dilin videosu yayında olabilir.
--
-- youtube_video_id: standart 11 karakterlik YouTube video kimliği (^[A-Za-z0-9_-]{11}$).
-- youtube_upload_date: videonun YouTube'daki gerçek yayın tarihi (DATE). VideoObject JSON-LD
-- yalnızca her iki alan birlikte dolu olduğunda üretilir; topic_translation.published_at
-- hiçbir zaman video tarihi olarak kullanılmaz.
ALTER TABLE topic_translation
    ADD COLUMN youtube_video_id VARCHAR(20),
    ADD COLUMN youtube_upload_date DATE;

ALTER TABLE topic_translation
    ADD CONSTRAINT chk_topic_translation_youtube_video_id
        CHECK (youtube_video_id IS NULL OR youtube_video_id ~ '^[A-Za-z0-9_-]{11}$');

ALTER TABLE topic_translation
    ADD CONSTRAINT chk_topic_translation_youtube_upload_date_requires_video
        CHECK (youtube_upload_date IS NULL OR youtube_video_id IS NOT NULL);
