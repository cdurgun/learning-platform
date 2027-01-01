-- Giriş yapmış kullanıcıların tamamladığı dersleri tutan ilerleme tablosu.
--
-- İlerleme TopicTranslation değil Topic seviyesindedir: bir dersi /en/topics/{slug} veya
-- /tr/topics/{slug} üzerinde tamamlayan kullanıcı için ders her iki dilde de tamamlanmış sayılır.
-- Anonim ziyaretçiler bu tabloya dokunmaz (ek sorgu = 0).
--
-- UNIQUE (user_id, topic_id) kısıtı PostgreSQL'de (user_id, topic_id) üzerinde otomatik bir
-- B-tree indeks kurar; hem "kullanıcının tüm tamamladığı dersler" (WHERE user_id = ?) hem de
-- tekil ders kontrolü/silme (WHERE user_id = ? AND topic_id = ?) bu indeksi doğrudan kullanır.
CREATE TABLE user_topic_progress
(
    id           BIGSERIAL PRIMARY KEY,
    user_id      BIGINT    NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    topic_id     BIGINT    NOT NULL REFERENCES topic (id) ON DELETE CASCADE,
    completed_at TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT uq_user_topic_progress UNIQUE (user_id, topic_id)
);
