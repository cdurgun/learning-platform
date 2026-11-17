# LearnForgeX – Google Indexleme Araştırması

**Araştırma dönemi:** 11–13 Kasım 2026
**Kapsam:** `learnforgex.com` (Search Console Domain property), canlı site `https://www.learnforgex.com`
**Durum:** Teknik araştırma tamamlandı. Bu doküman yalnızca araştırma kaydıdır; hiçbir kod, yapılandırma, migration ya da SEO ayarı bu araştırma sırasında değiştirilmedi.

İlgili doküman: `docs/google-seo-adsense-plan.md` (SEO yol haritası ve daha önce alınan kararlar).

## İçindekiler

1. [Executive Summary](#executive-summary)
2. [Research Timeline](#research-timeline)
3. [Google Indexing Statistics](#google-indexing-statistics)
4. [Indexed vs Non-Indexed Analysis](#indexed-vs-non-indexed-analysis)
5. [Turkish vs English Content Analysis](#turkish-vs-english-content-analysis)
6. [Lost Indexed Pages Investigation](#lost-indexed-pages-investigation)
7. [Technical SEO Findings](#technical-seo-findings)
8. [PDF and Crawl Statistics](#pdf-and-crawl-statistics)
9. [Deployment Regression Investigation](#deployment-regression-investigation)
10. [Google Rendered HTML Comparison](#google-rendered-html-comparison)
11. [Backlink and Search Performance](#backlink-and-search-performance)
12. [Confirmed Findings](#confirmed-findings)
13. [Hypotheses and Unverified Findings](#hypotheses-and-unverified-findings)
14. [Recommended Actions](#recommended-actions)
15. [Deferred Improvements](#deferred-improvements)
16. [Monitoring Plan](#monitoring-plan)
17. [Final Assessment](#final-assessment)

## Veri kaynakları ve sınırları

Dokümandaki her bulgu aşağıdaki kaynaklardan birine dayanır. Kaynaklar birbirinin yerine kullanılmamalıdır.

| Kısaltma | Kaynak | Ne gösterir | Sınırı |
|---|---|---|---|
| **GSC** | Google Search Console raporları (Pages, Crawl stats, Links, Performance, Manual actions, Security issues) | Google'ın kendi kayıtları | Raporlar birkaç gün gecikmeli; "Son güncelleme" 6 Kasım ve 9 Kasım 2026 |
| **GSC-URL** | URL Inspection, kayıtlı ("Google index") görünüm | Google'ın son taramasındaki durum, user-declared ve Google-selected canonical | "View crawled page" yalnızca indexli sayfalarda açık |
| **GSC-Live** | URL Inspection, "Test live URL" | Google'ın test anında aldığı HTML ve render sonucu | Geçmişteki tarama değildir; Google-selected canonical göstermez |
| **Claude taraması** | `curl` ile canlı siteye yapılan istekler (11 Kasım 2026) | Sitenin o an döndürdüğü yanıt | Googlebot User-Agent'ı taklit edildi; gerçek Googlebot doğrulaması DEĞİLDİR |
| **Railway** | `railway logs --http`, `railway deployment list` (salt-okunur) | İstek logları, deployment–commit eşleşmesi | HTTP logları yalnızca güncel deployment için alınabildi (3,6 saatlik örnek) |
| **Git** | Depo geçmişi | Hangi deployment'ta hangi dosyanın değiştiği | Google'a sunulan HTML'i doğrudan göstermez |
| **Yerel ölçüm** | `content/*.md` ve taranan HTML üzerinde script ölçümleri | Kelime sayısı, kod payı, link sayıları | Kalite ölçüsü değil, kaba nicel göstergeler |

Erişilemeyen veriler: indexlenmeyen sayfalar için Google'ın geçmişte aldığı HTML; üçüncü taraf backlink verisi (Ahrefs, Semrush vb.); eski deployment'ların HTTP logları.

## Executive Summary

- **Teknik SEO açısından doğrulanmış kritik bir indexleme hatası bulunmadı.** Sitemap'teki 359 URL'in tamamı 200 dönüyor, kendi canonical'ını taşıyor, `noindex` içermiyor; hreflang 335 ders sayfasında karşılıklı ve hatasız (Claude taraması). İncelenen 11 URL'in hepsinde Google-selected canonical, sayfanın kendisi (GSC-URL).
- **Index küçülüyor.** Indexli URL sayısı 9 Ekim'de yaklaşık 265 iken 6 Kasım verisinde 200, 9 Kasım verisinde 188 (GSC). 6–9 Kasım arasında düşen 10 ders, yeniden taranmadan index dışına çıktı.
- **İçerik ölçümleri indexlenen ve indexlenmeyen dersleri ayırmıyor.** "Crawled – currently not indexed" dersler daha kısa değil, tersine daha uzun ve daha çok örnekli. Fark kurs/konu bazında yoğunlaşıyor.
- **Ortak ders şablonunun indexlenmeyi engellediğine dair kanıt yok.** Indexli 178 dersin 99'u 24 Ekim'den sonra, 41'i son ortak şablon değişikliğinden (28 Ekim) sonra tarandı ve indexli kaldı.
- **Deployment kaynaklı doğrulanmış bir problem yok.** 24 Ekim, 3, 5 ve 6 Kasım deployment'ları ders şablonuna, canonical/hreflang'a, sitemap'e ya da yanıt başlıklarına dokunmadı.
- **Site düzeyindeki sinyaller zayıf.** GSC Links raporunda dış bağlantı sayısı 0; son 28 günde 369 gösterim ve 2 tıklama. Manual actions ve Security issues: sorun yok.
- **Karar:** toplu ders yeniden yazımı ve ek teknik SEO değişiklikleri yapılmayacak. Öncelik backlink kazanımı, organik görünürlük ve düzenli takip.

## Research Timeline

| Tarih | Aşama | Yapılan | Ana sonuç |
|---|---|---|---|
| 11 Kas 2026 | 1. İlk inceleme | GSC ekran görüntüleri; canlı sitenin taranması (robots, sitemap, 359 URL) | Sitemap temiz. Üç öneri/iddia sonradan geri alındı (bkz. aşağı) |
| 11 Kas 2026 | 2. Doğrulama | GSC'deki tüm listelerin okunması; Crawl stats; Railway logları; TR/EN gövde karşılaştırması | 404'ler Eylül kesintisine ait; PDF tarama payı %8; TR sayfalar kopya değil |
| 12 Kas 2026 | 3. İçerik ve iç link | 335 dersin ölçümü; link grafiği; GSC'nin 9 Kasım güncellemesi | İçerik ayırt etmiyor; index 200 → 188; dış bağlantı 0 |
| 12 Kas 2026 | 4. Index kaybı | 10 düşen sayfa ve `/tr` için URL Inspection; `/tr` canlı testi; performans dökümü | Google-selected canonical hepsinde sayfanın kendisi |
| 12 Kas 2026 | 5. Deployment geçmişi | Railway deployment'ları ↔ commit eşleşmesi; ilgili diff'ler | Deployment kaynaklı doğrulanmış problem yok |
| 12–13 Kas 2026 | 6. Google'ın gördüğü HTML | 3 indexli sayfa (kayıtlı HTML), 3 indexsiz sayfa (canlı test) | Anlamlı fark yok; geçici Bootstrap CSS hatası tekrarlanmadı |

### Sonradan düzeltilen ilk rapor bulguları

Aşama 1'de yazılan aşağıdaki maddeler, GSC verisi okunduktan sonra geri alındı. Araştırma geçmişi kaybolmasın diye burada duruyor; güncel sonuç sağ sütundadır.

| İlk rapordaki ifade | Neden yanlıştı | Güncel sonuç |
|---|---|---|
| "PDF linkleri tarama bütçesini yiyor; `robots.txt`'ye `Disallow: /*/topics/*/pdf` ekleyin" | Ölçülmeden varsayıldı. `robots.txt` ile engellenen bir URL'de Google `X-Robots-Tag: noindex` başlığını göremez; o sırada indexte duran PDF'ler düşmek yerine kalırdı. PDF'lerin tarama payı da %8 çıktı | **PDF `robots.txt` engellemesi yapılmayacak.** `noindex` başlığı yerinde kalıyor |
| "10 açıklama (`seo_description`) yineleniyor" | Script'teki ayrıştırma hatası (`\|` içeren metinler yanlış bölündü) | Yinelenen açıklama sayısı 0 |
| "404 listesinin bir kısmı sondaki eğik çizgi ve Cloudflare e-posta linkinden geliyor olabilir" | Tahmindi | 26 kaydın hiçbiri bu türden değil; hepsi Eylül'de taranmış gerçek adresler |
| "8 Türkçe dersin başlığı İngilizcesiyle aynı; Google kopya sayabilir" | Başlık aynı ama gövde incelenmemişti | Gövdeler özgün Türkçe; üç derste iki dil de aynı başlıkla indexli |
| "Düzeltmeye değer: sondaki eğik çizgi 404'ü" | Etkisi ölçülmemişti | GSC'de, sitemap'te ve dahili linklerde böyle URL yok; ertelendi |

## Google Indexing Statistics

### Page indexing raporu (GSC)

| Durum | 6 Kas 2026 verisi | 9 Kas 2026 verisi |
|---|---|---|
| Indexed | 200 | 188 |
| Not indexed (toplam) | 213 | 225 |
| Crawled – currently not indexed | 55 | 65 |
| Discovered – currently not indexed | 91 | 91 |
| Excluded by 'noindex' tag | 36 | 38 |
| Not found (404) | 26 | 26 |
| Page with redirect | 5 | 5 |
| Alternate page with proper canonical tag | 0 | 0 |

"Crawled – currently not indexed" doğrulaması 12 Ekim'de başlatılmış, 13 Ekim'de "Failed" olmuş. Bu kategoride kaynak "Google systems" olduğu için düzeltilecek bir site hatası anlamına gelmez.

### Listelerin içeriği (6 Kasım verisi)

| Liste | İçerik |
|---|---|
| Indexed (200) | 188 ders, 7 kurs/anasayfa (`/en`, 6 kurs sayfası), 5 PDF |
| Crawled – not indexed (55) | 53 ders (32 EN, 21 TR), 1 PDF (son tarama 1 Eylül), `/tr` anasayfası (son tarama 12 Eylül) |
| Discovered – not indexed (91) | 75 ders (16 EN, 59 TR), 16 statik/kurs sayfası (about, contact, privacy, terms ve dört kurs sayfası, iki dilde), 0 PDF |
| Excluded by noindex (36) | 24 PDF (son tarama 12 Ekim – 7 Kasım), 12 quiz sayfası (28 Ağustos – 8 Eylül) |
| Not found (26) | 19 ders, 5 PDF, 2 www'siz adres; tamamı 6–29 Eylül'de taranmış |
| Page with redirect (5) | `http://www.learnforgex.com/`, `https://www.learnforgex.com/`, `http://learnforgex.com/`, `https://learnforgex.com/`, `https://learnforgex.com/en` |

Sitemap'teki 335 ders URL'inin dağılımı (6 Kasım): 188 indexli + 53 crawled + 75 discovered + 19 bayat 404 = 335.

9 Kasım verisinde indexli 188 URL'in 178'i ders; kalan 10 URL kurs/anasayfa sayfaları ve PDF'lerdir (bu 10'un dökümü yeniden çıkarılmadı).

### Zaman içindeki seyir (GSC grafiğinden okunan yaklaşık değerler)

Değerler grafik çubuklarının piksel yüksekliğinden hesaplandı; ±3 sayfa hata payı vardır. Grafik verisi 9 Ekim 2026'da başlıyor.

| Dönem | Indexli (yaklaşık) | Crawled – not indexed |
|---|---|---|
| 9–12 Eki | 265 | 3–5 |
| 13–16 Eki | 262 | 13 |
| 17–19 Eki | 256 | 14 |
| 20–23 Eki | 247 | 20 |
| 24 Eki – 6 Kas | 197–200 | 55 |
| 7–9 Kas | 188 | 65 |

### 17 Kasım 2026 ölçümü (GSC, takip)

Kaynak: Page indexing raporu ve "Crawled – currently not indexed" doğrulama ekranının export'u (`learnforgex.com-Coverage-Validation-2026-11-17.xlsx`, 80 URL). Raporun "son güncelleme" tarihi ekran görüntüsünde görünmüyordu; GSC raporları birkaç gün gecikmelidir. Hiçbir kod ya da ayar değiştirilmedi.

| Durum | 6 Kas | 9 Kas | 17 Kas |
|---|---|---|---|
| Indexed | 200 | 188 | **173** |
| Not indexed (toplam) | 213 | 225 | **240** |
| Crawled – currently not indexed | 55 | 65 | **80** |
| Discovered – currently not indexed | 91 | 91 | 91 |
| Excluded by 'noindex' tag | 36 | 38 | 38 |
| Not found (404) | 26 | 26 | 26 |
| Page with redirect | 5 | 5 | 5 |

Artışın tamamı "Crawled – currently not indexed" kategorisindedir; diğer kategoriler 9 Kasım'dan beri sabit, yani yeni bir teknik hata türü ortaya çıkmadı. 9 Ekim'deki yaklaşık 265 indexli sayfaya göre toplam kayıp yaklaşık 92 sayfadır. Doğrulama hâlâ "Failed" (başlangıç 12 Ekim, başarısızlık 13 Ekim); kaynak "Google systems" olduğundan bu, düzeltilecek bir site hatası değil, Google'ın kendi kararıdır ve GSC bu kategoride neden vermez.

Export'un içeriği (URL'den dil çıkarılarak sayıldı):

| | 6 Kas | 17 Kas |
|---|---|---|
| Ders sayfası | 53 (32 EN, 21 TR) | **77 (48 EN, 29 TR)** |
| Anasayfa | `/tr` | `/tr` ve **`/en`** |
| PDF | 1 | 1 |

- Doğrulama sekmeleri: Failed 67, Pending 13. Pending'in 13 URL'inin son taraması 1 Eylül – 9 Ekim arasındadır; Google bunları kararından sonra yeniden taramamıştır. `/tr` son taramasını hâlâ 12 Eylül'de görüyor.
- **`/en` anasayfası yeni düşenler arasındadır** (6 Kasım'da indexliydi; son tarama 13 Kasım). Teyit için URL Inspection ile user-declared ve Google-selected canonical karşılaştırılmadı, bu hâlâ yapılacak.
- "Lost Indexed Pages Investigation" bölümündeki 12 sayfanın hiçbiri geri dönmedi; hepsi listede.
- "Deferred Improvements" bölümündeki 10 deneme adayının tamamı listededir.
- Aynı slug'ın EN ve TR'si birlikte düşenler: `introduction-to-exceptions`, `spring-ioc-container`, `abstract-class`, `reflection`, `dependency-injection`, `interface`, `spring-mvc-fundamentals`, `primitive-parallel-streams`, `component-scanning`.
- Konu dağılımı geniştir (temel Java, Spring, Docker, Git, AI, React); tek bir kategoriye yoğunlaşma yoktur.

Sınır: Export yalnızca URL, tarama tarihi ve durum içerir; düşüşün nedeni bu veriden çıkarılamaz. Dil dağılımı her dildeki toplam ders sayısına oranlanmadı, bu yüzden "bir dil diğerinden daha çok düşüyor" sonucu çıkarılmamalıdır.

### Crawl stats (GSC, yaklaşık 5 Ekim – 9 Kasım 2026)

| Ölçü | Değer |
|---|---|
| Toplam tarama isteği | 550 |
| Toplam indirme | 11,3 MB |
| Ortalama yanıt süresi | 400 ms |
| Host dağılımı | `www.learnforgex.com` 494, `learnforgex.com` 56; ikisi de "No problems" |
| Yanıt | 200: %87, 301: %7, 302: %6, 404: <%1, 5xx: <%1 |
| Amaç | Refresh %98, Discovery %2 |
| Dosya türü | HTML %59, diğer %12, CSS %10, PDF %8, görsel %6 |
| Googlebot türü | Smartphone %74, sayfa kaynağı yükleme %17, Desktop %5, Image %4 |

### Diğer GSC raporları (12 Kasım 2026)

- **Manual actions:** "No issues detected".
- **Security issues:** "No issues detected".

## Indexed vs Non-Indexed Analysis

Ölçümler 6 Kasım verisindeki durumlara göre yapıldı (yerel ölçüm; 188 indexli, 53 crawled, 75 discovered, 19 bayat 404 ders).

### Medyan değerler

| Ölçü | Indexli | Crawled | Discovered |
|---|---|---|---|
| Düzyazı kelime sayısı | 1.224 | 1.684 | 1.216 |
| Kod satırı (gömülü örnekler dahil) | 98 | 266 | 165 |
| Sayfa metninde kod payı | %33 | %41 | %42 |
| Kod bloğundan sonraki açıklama (kelime) | 36 | 43 | 39 |
| H2 bölüm sayısı | 11 | 14 | 12 |
| Tahmini süre (dk) | 20 | 35 | 24 |
| En yakın derse TF-IDF benzerliği | 0,25 | 0,26 | 0,20 |
| Aldığı dahili link (sayfa sayısı) | 180 | 180 | 181 |

"Kod bloğundan sonraki açıklama" ölçümü kabadır: yalnızca koddan sonraki paragrafa bakar, açıklama koddan önce geliyor olabilir.

### Kurs ve kategori bazında index oranı

| Kurs | Ders (EN+TR) | Indexli | Oran |
|---|---|---|---|
| AI | 35 | 31 | %89 |
| React | 64 | 48 | %75 |
| Docker | 18 | 13 | %72 |
| Git & GitHub | 22 | 15 | %68 |
| PostgreSQL | 28 | 15 | %54 |
| Java | 90 | 37 | %41 |
| Spring Boot | 78 | 29 | %37 |

En düşük kategoriler: `spring-core` 1/10 (%10), `spring-mvc` 4/18 (%22), Java `exceptions` 4/14 (%29).

### Gözlemler

- **Java içinde hiçbir ölçü ayırmıyor.** Indexli ve crawled Java dersleri kelime, kod ve süre açısından aynı (ör. EN: 1.221 / 1.385 kelime, 202 / 210 kod satırı).
- **Tek tutarlı örüntü Spring'de.** Crawled Spring dersleri medyan 2.215–2.508 kelime, 532–654 kod satırı, 16 kod bloğu, iki mini proje; indexli Spring dersleri 1.466–1.511 kelime, 209–217 kod satırı.
- **Süre arttıkça crawled oranı artıyor.** 46 dk ve üstü 20 dersin %55'i crawled; 15 dk ve altı 74 dersin %3'ü.
- **İç link yapısı tüm derslerde aynı.** Kenar menü her sayfada o dildeki bütün dersleri listeliyor; her ders 180–181 sayfadan link alıyor, anasayfadan derinlik 1. İçerik alanındaki ders linkleri (breadcrumb ve önceki/sonraki dahil) her grupta medyan 5.
- **Tüm derslerde ortak, ayırt edici olmayan özellikler:** öğrenme hedefi listesi yok (335 dersin 4'ünde var), ders gövdesinde dış kaynak linki yok, görsel ve tablo yok.
- **EN/TR çift sonuçları:** 64 derste iki dil de indexli; 27 derste EN indexli, TR discovered; 12'şer derste biri indexli diğeri crawled; 7 derste iki dil de crawled (`abstract-class`, `component-scanning`, `dependency-injection`, `primitive-parallel-streams`, `reflection`, `spring-ioc-container`, `spring-mvc-fundamentals`).

Bu örüntüler korelasyondur; hangisinin, ya da herhangi birinin, Google'ın kararına yol açtığı gösterilemedi.

## Turkish vs English Content Analysis

### Başlığı iki dilde aynı olan 8 ders

Aşama 1'de `<title>` değeri EN ile aynı çıkan 8 Türkçe dersin gövdesi karşılaştırıldı (yerel ölçüm).

- Düzyazıda birebir aynı satır: 0–2 (30–141 satırdan).
- Kelime dağarcığı örtüşmesi (Jaccard): %3–13.
- Aynı olan: başlık ve H1 (İngilizce teknik terim) ile tasarım gereği ortak kod örnekleri.
- Sonuç: Türkçe sayfalar İngilizce sayfaların kopyası değil.

| Ders | EN (6 Kas) | TR (6 Kas) |
|---|---|---|
| `prompting-and-prompt-engineering` | indexli | indexli |
| `react-spring-boot-deployment` | indexli | indexli |
| `tools-and-function-calling` | indexli | indexli |
| `context-api` | indexli | discovered |
| `lazy-loading-code-splitting` | indexli | discovered |
| `react-router-basics` | discovered | indexli |
| `react-performance` | crawled | indexli |
| `terminal-operations` | crawled | discovered |

Üç derste aynı başlıkla iki dil de indexli; iki derste TR indexli, EN değil. Aynı başlık indexlemeyi engellemiyor.

### Dil bazında genel durum

| | EN | TR |
|---|---|---|
| Sitemap'teki ders | 167 | 168 |
| Indexli (6 Kas) | 107 (%64) | 81 (%48) |
| Crawled | 32 | 21 |
| Discovered | 16 | 59 |
| Bayat 404 | 12 | 7 |

- **Yapısal engel bulunmadı.** Kurs sayfaları, kenar menü, sitemap ve hreflang iki dilde simetrik; her EN dersi TR karşılığına dil düğmesiyle link veriyor. `claude-code-cli-commands` yalnızca TR'de yayında.
- **Fark tarama sırasında.** Google'ın İngilizce sayfaları önce taradığı görülüyor; nedeni bilinmiyor.
- **`/tr` anasayfası indexli değil** (ayrıntı: "Lost Indexed Pages Investigation").

## Lost Indexed Pages Investigation

### 6–9 Kasım arasında index dışına çıkan 10 ders

Hepsi 6 Kasım verisinde indexliydi, 9 Kasım verisinde "Crawled – currently not indexed". URL Inspection (GSC-URL, 12 Kasım) ortak sonuçları:

- Sayfa getirme: başarılı; tarama ve indexleme izinli; Googlebot smartphone.
- **User-declared canonical:** sayfanın kendi adresi.
- **Google-selected canonical:** "Inspected URL" (aynı adres).
- Canlı durum (Claude taraması, 12 Kasım): HTTP 200, `noindex` yok, hreflang `en`/`tr`/`x-default` tam.

| Sayfa | Son tarama (GSC) | Son içerik değişikliği (Git) | 28 günlük gösterim |
|---|---|---|---|
| `/en/topics/lists-and-keys` | 3 Kas | 18 Ağu | – |
| `/en/topics/switch` | 25 Eki | 19 Eki (örnek kod) | 2 |
| `/tr/topics/collectors` | 22 Eki | 19 Eki | 2 |
| `/tr/topics/scanner` | 20 Eki | 22 Eki (örnek kod) | 12 |
| `/en/topics/spring-boot-microservice-basics` | 18 Eki | 18 Ağu | 3 |
| `/en/topics/introduction-to-mcp` | 17 Eki | 22 Ağu | 1 |
| `/en/topics/java-bean-validation` | 14 Eki | 24 Ağu | 6 (1 tıklama) |
| `/en/topics/generative-ai` | 13 Eki | 22 Ağu | – |
| `/en/topics/configuration-management` | 13 Eki | 23 Ağu | – |
| `/tr/topics/observability` | 8 Eyl | 23 Ağu | – |

- 7 sayfa Ağustos'tan beri değişmedi. `switch`, `collectors` ve `scanner` 17–22 Ekim'de "Beklenen Çıktı" paneli aldı.
- Sayfalar son taramalarından günler ya da haftalar sonra düştü; yani karar yeni bir taramayla tetiklenmedi.
- `scanner` (TR) paneli 24 Ekim'de yayına girdi, Google'ın son taraması 20 Ekim: Google yeni hâlini görmeden düşürdü.

### `/tr` anasayfası

| | Sonuç |
|---|---|
| Kayıtlı durum (GSC-URL) | "Crawled – currently not indexed"; son tarama 12 Eylül 2026, getirme başarılı |
| User-declared canonical | `https://www.learnforgex.com/tr` |
| Google-selected canonical (kayıtlı) | "Inspected URL" |
| Canlı test (GSC-Live, 12 Kas 2026 22:44) | "URL is available to Google", "Page can be indexed", getirme başarılı |
| Google-selected canonical (canlı test) | Gösterilmiyor: "Only determined after indexing" |
| `/en` ile karşılaştırma | Yapı aynı: kendi canonical'ı, karşılıklı hreflang, tek `<h1>`, JSON-LD; 167/168 ders linki; 7.402/6.588 kelime |

`/en` indexli. `/tr`'nin neden indexlenmediği bilinmiyor; bilinen tek şey Google'ın sayfayı 12 Eylül'den beri yeniden taramadığı. Kod değişikliği gerekmiyor.

## Technical SEO Findings

Aksi belirtilmedikçe Claude taraması, 11 Kasım 2026.

| Alan | Bulgu |
|---|---|
| `robots.txt` | `Allow: /`, `Disallow: /media/reels/`, sitemap adresi doğru |
| Sitemap | 359 URL (335 ders, 14 kurs sayfası, 8 statik sayfa, 2 anasayfa); hepsi 200; ders URL'lerinde `lastmod` ve hreflang var |
| Canonical | 359 URL'in tamamında kendi adresi; parametreli URL (`?utm=1`) de parametresiz adrese canonical veriyor |
| Hreflang | 335 ders sayfasında karşılıklı ve hatasız; `x-default` İngilizce'ye, EN yoksa TR'ye düşüyor |
| Meta robots / `X-Robots-Tag` | Sitemap'teki hiçbir URL'de yok; PDF yanıtında `X-Robots-Tag: noindex`; login, register, quiz ve 404 sayfalarında `noindex` (bilinçli) |
| HTTP durumları | `http://` ve www'siz adresler 301 ile www'ye; `/` → `/en` 302; eski `/topics/{slug}?lang=` adresleri 301; en uzun zincir 2 adım |
| Sondaki eğik çizgi | `/en/`, `/en/topics/enum/`, `/en/courses/java/` 404. GSC'de, sitemap'te ve dahili linklerde böyle URL yok; ölçülen etki sıfır |
| Dahili linkte 404 | Yalnızca Cloudflare'ın `/cdn-cgi/l/email-protection` linki |
| Cache başlıkları | Ders sayfaları `no-cache, no-store`; `ETag`/`Last-Modified` yok; `If-Modified-Since` isteğine 200. Statik dosyalar `max-age=31536000` ve `ETag` ile |
| Sıkıştırma | Brotli; 138 KB'lık ders sayfası hatta yaklaşık 20 KB |
| Sayfa yapısı | Tek `<h1>`; her sayfada yaklaşık 190 linkli menü (yaklaşık 80 KB); statik sayfalarda asıl metin kısa (İletişim: yaklaşık 400 karakter) |
| Başlık ve açıklama | Yinelenen açıklama yok; 8 TR başlık EN ile aynı; 254 açıklama 160 karakteri aşıyor |
| HTML yorumları | Şablonlardaki geliştirici yorumları herkese açık HTML'e çıkıyor: bir ders sayfasında 30 blok, yaklaşık 9 KB (sayfanın yaklaşık %7'si). SEO sorunu olduğuna dair kanıt yok |

### 404 kayıtları

- 26 adresin tamamı 6–29 Eylül 2026'da taranmış (biri tarihsiz); hepsi şu an çalışıyor (www'siz olanlar tek 301 ile).
- Tarihler, `docs/google-seo-adsense-plan.md`'deki "site bir süre Railway'de kapalıydı" notuyla uyumlu. Kesinti tarihleri Railway'den bağımsız doğrulanamadı.
- GSC doğrulaması "Started" durumunda.

## PDF and Crawl Statistics

| Konu | Bulgu | Kaynak |
|---|---|---|
| URL yapısı | `/{lang}/topics/{slug}/pdf`; her ders sayfasında düz bir link; 335 adres | Claude taraması |
| Üretim | Her istekte yeniden üretiliyor (`TopicController.pdf`); önbellek yok; yanıt `no-store`; art arda iki indirmenin hash'i farklı | Git, Claude taraması |
| Maliyet | PDF ortalama 128 ms, ders sayfası 107 ms | Railway (32 PDF isteği, 3,6 saatlik örnek) |
| `noindex` | `X-Robots-Tag: noindex` canlıda geliyor; 5 Ekim 2026'da eklendi (`3a77abc`) | Git, Claude taraması |
| Google'ın işlemesi | 24 PDF "Excluded by noindex" listesinde | GSC |
| Tarama payı | Google isteklerinin %8'i (550'nin yaklaşık 44'ü); "Discovered" kuyruğunda 0 PDF | GSC |
| Indexteki PDF'ler | 6 Kasım verisinde 5 PDF indexli; hepsi 1–9 Eylül'de, `noindex` eklenmeden önce taranmış | GSC |
| Diğer botlar | Örnekteki 28 PDF isteğinin çoğu Meta'ya ait görünen IP'lerden (tarayıcı User-Agent'ıyla), ExaSearchBot ve PetalBot'tan | Railway |

6 Kasım'da indexte olan PDF'ler: `tools-and-function-calling` (tr, en), `tokens-and-context-windows` (tr), `controlling-agent-behavior` (tr), `records` (tr).

Sonuç: PDF'lerin önemli bir tarama maliyeti oluşturduğuna dair kanıt yok. `robots.txt` engellemesi, indexteki PDF'lerin `noindex` görülerek düşmesini önleyeceği için yapılmayacak.

Railway örneğinde Google IP aralığından (66.249.66.x) yalnızca 7 istek vardı ve hiçbiri PDF değildi; bu IP'ler için ters DNS doğrulaması yapılmadı.

## Deployment Regression Investigation

Railway deployment'ları commit'leriyle eşleştirildi ve aralarındaki farklara bakıldı (Railway, Git; 12 Kasım 2026).

| Deployment | Commit | Değişen | Ders sayfası çıktısına etkisi |
|---|---|---|---|
| 24 Eki 12:33 | `a9d45fe` | 13 örnek dosyası, 4 migration | Yalnızca `arrays`, `scanner`, `string`, `wrapper-classes`: "Beklenen Çıktı" paneli ve `updated_at` |
| 24 Eki 20:20 | `4f623e3` | Google girişi: `SecurityConfig`, auth şablonları, `custom.css`, `application-prod.yml` | Tüm sayfalarda yalnızca CSS dosya adındaki hash |
| 25 Eki | `12774ee` | Google girişi düzeltmeleri, mesaj metinleri | Yok |
| 3 Kas | `2ffd953` | 34 örnek dosyası, 6 migration | Yalnızca `date-time`, `enum`, `file-reading`, `file-writing`, `records`, `reflection` |
| 5 Kas | `b002c25` | 4 ders metni, 2 örnek | Yalnızca `primitive-parallel-streams`, `terminal-operations` |
| 6 Kas | `0410a53` | Dokümanlar; `application.yml`'de yalnızca yorum satırları | Yok |

Bu deployment'larda `topic.html`, `layout.html`, `SitemapController`, `WebConfig`, canonical/hreflang ve `robots.txt` değişmedi. 24 Ekim'de eklenen prod oturum çerezi ayarına (`secure`, `same-site: lax`) rağmen anonim ders sayfası `Set-Cookie` göndermiyor (Claude taraması, 12 Kasım).

Aynı döneme düşen ve tüm ders sayfalarının HTML'ini değiştiren commit'ler:

| Tarih | Commit | Değişiklik |
|---|---|---|
| 11 Eki | `372b214` | Yazar ve "son güncelleme" satırı, sitemap'e `lastmod` |
| 13 Eki | `2290f43` | Navbar ve footer'a YouTube/Instagram linkleri |
| 17 Eki | `4e59d85`, `7767bc5` | Mobil düzen, Bootstrap CSS'in siteden sunulması |
| 18 Eki | `9438c68` | "Beklenen Çıktı" panelleri (`MarkdownService`) |
| 28 Eki | `358c629` | AI Tutor: `topic.html` ve `layout.html` (yalnızca ADMIN'e görünen bölümler) |

Tarih karşılaştırması:

- **6–9 Kasım düşüşü:** 10 sayfanın son taraması 8 Eylül – 3 Kasım; 25 Ekim'den sonraki hiçbir deployment bu sayfaların içeriğine dokunmadı.
- **24 Ekim sıçraması (yaklaşık 50 sayfa):** o gün tüm sayfalarda değişen tek şey `<head>` içindeki CSS dosya adı. Nedensellik kanıtı yok.
- **Karşı kanıt:** indexli derslerin son tarama dağılımı (bkz. "Google Rendered HTML Comparison") güncel şablonla taranan sayfaların indexli kaldığını gösteriyor.

Sonuç: deployment kaynaklı doğrulanmış problem yok.

## Google Rendered HTML Comparison

URL Inspection ile 12–13 Kasım 2026'da yapıldı.

**Erişim sınırı:** indexlenmeyen sayfalarda "View crawled page" devre dışı (`aria-disabled="true"`). Bu sayfalar için Google'ın geçmişte aldığı HTML'e erişilemedi; yerine canlı test çalıştırıldı. Canlı test, Google'ın karar anında gördüğü HTML değildir.

| Sayfa | Durum | Kaynak | HTML (karakter) | Ana metin (kelime) | Kod bloğu | Kaynak yükleme |
|---|---|---|---|---|---|---|
| `/en/topics/switch` | indexsiz | GSC-Live, 12 Kas | 130.922 | 2.626 | 16 | hepsi yüklendi |
| `/en/topics/nested-loops` | indexli | GSC-URL, tarama 15 Eki | 139.265 | 2.824 | 11 | hepsi yüklendi |
| `/tr/topics/scanner` | indexsiz | GSC-Live, 12 ve 13 Kas | 135.936 | 2.639 | 11 | hepsi yüklendi |
| `/tr/topics/enum` | indexli | GSC-URL, tarama 6 Kas | 140.719 | 2.302 | 21 | hepsi yüklendi |
| `/en/topics/java-bean-validation` | indexsiz | GSC-Live, 12 ve 13 Kas | 125.122 | 2.862 | 8 | ilk testte 1/8 yüklenemedi, ikinci testte hepsi yüklendi |
| `/en/topics/validation-exception-handling` | indexli | GSC-URL, tarama 6 Kas | 165.934 | 4.305 | 16 | hepsi yüklendi |

"Ana metin" burada `<main>` içindeki tüm görünür metindir (kod ve quiz dahil); "Indexed vs Non-Indexed Analysis" bölümündeki düzyazı kelime sayısıyla karşılaştırılmamalıdır.

Altı sayfanın hepsinde aynı: HTTP 200 ve `text/html`; meta robots yok; canonical sayfanın kendisi; hreflang `en`/`tr`/`x-default` tam; JSON-LD `LearningResource` ve `BreadcrumbList` geçerli; ana ders metni HTML'de tam; tek `<h1>`; kod vurgulama çalışmış (259–709 `hljs` öğesi); canlı testlerde JavaScript konsol mesajı yok.

`nested-loops`'un indexteki kopyası 17 Ekim öncesi şablondur (Bootstrap CDN'den, `dateModified` 2026-08-23). `enum` (TR) ve `validation-exception-handling` güncel şablonla indexli.

### Bootstrap CSS geçici hatası

- **İlk test (12 Kas 2026, 23:31):** `/en/topics/java-bean-validation` canlı testinde 8 kaynaktan 1'i yüklenemedi: `/css/bootstrap.min-a549af2a81cd9900ee897d8bc9c4b5e9.css`, hata türü "Other error". Ekran görüntüsü stilsiz çıktı.
- **Tekrar test (13 Kas 2026, 00:23):** "All resources were loaded", konsol mesajı yok, ekran görüntüsü stilli ve ders metni görünür.
- Aynı dosya diğer canlı testlerde de sorunsuz yüklendi. Hata geçiciydi; kalıcı bir sorun olduğuna dair kanıt yok.

### Indexli derslerin son tarama tarihleri (GSC, 9 Kasım verisi)

| Son tarama | Indexli ders |
|---|---|
| 18 Ekim öncesi | 48 |
| 18–23 Ekim | 31 |
| 24–28 Ekim | 58 |
| 29 Ekim ve sonrası | 41 |
| Toplam | 178 |

99 ders 24 Ekim deployment'ından sonra, 41 ders son ortak şablon değişikliğinden (28 Ekim) sonra tarandı ve indexli kaldı.

Sonuç: Google'ın gördüğü HTML açısından indexlenen ve indexlenmeyen sayfalar arasında anlamlı bir fark bulunmadı.

## Backlink and Search Performance

### Backlink (GSC Links raporu, 12 Kasım 2026)

- "External links: Total 0"; bağlantı veren site ve bağlantı metni yok.
- "Internal links: Total 497".
- **Yorum sınırı:** bu rapor Google'ın bu mülk için kaydettiği bağlantıların örneklemidir ve gecikmeli güncellenir. "İnternette siteye hiç link yok" anlamına gelen kesin bir ölçüm DEĞİLDİR.
- Üçüncü taraf backlink verisine (Ahrefs, Semrush vb.) erişilmedi ve web araması yapılmadı. Railway logunda AhrefsBot'un siteyi taradığı görüldü.

### Arama performansı (GSC, 12 Kasım 2026 itibarıyla son 28 gün)

| Ölçü | Değer |
|---|---|
| Toplam gösterim | 369 |
| Toplam tıklama | 2 |
| Ortalama TO | %0,5 |
| Ortalama konum | 14,8 |
| Gösterim alan sayfa | 108 |
| Görünen sorgu | 19 |

- **En çok gösterim alan dersler:** `query-methods-and-jpql` (30), `select-and-filtering` (23), `queues-collections-utility` (23), `nested-loops` (21), `dynamic-queries-with-specifications` (18), `rebase-and-squash` (17); hepsi EN. Ardından TR `spring-batch` (14).
- **Tıklama alanlar:** `/en/topics/dynamic-queries-with-specifications` (1), `/en/topics/java-bean-validation` (1).
- **Gösterim alıp index kaybedenler:** TR `scanner` (12), EN `java-bean-validation` (6), EN `wildcards` (6), EN `spring-boot-microservice-basics` (3), TR `collectors` (2), EN `switch` (2), EN `event-driven-kafka` (1), EN `introduction-to-mcp` (1).
- **Dil:** ders sayfalarında EN 288 gösterim (59 sayfa), TR 101 gösterim (37 sayfa).
- **Ülke:** ABD 76, Türkiye 75, Hindistan 26 (1 tıklama), Belçika 2 (1 tıklama).
- **PDF'ler:** indexteki PDF'ler 6 gösterim almış.

| Kurs | Gösterim | Indexli ders / toplam (9 Kas) |
|---|---|---|
| Java | 128 | 34 / 90 |
| Spring Boot | 106 | 25 / 78 |
| PostgreSQL | 47 | 15 / 28 |
| React | 47 | 47 / 64 |
| Git & GitHub | 29 | 15 / 22 |
| AI | 23 | 29 / 35 |
| Docker | 9 | 13 / 18 |

Sayfa satırlarının toplamı (419) genel toplamı (369) aşıyor; bir sorgu gösteriminde birden çok sayfa sayılabildiği için bu beklenen bir durumdur. En çok gösterimi Java ve Spring alıyor; index oranı en düşük kurslar da bunlar.

## Confirmed Findings

Aşağıdakiler doğrudan veriyle doğrulanmıştır.

1. Sitemap'teki 359 URL 200 dönüyor, kendi canonical'ını taşıyor ve `noindex` içermiyor (Claude taraması, 11 Kas).
2. Hreflang 335 ders sayfasında karşılıklı ve hatasız (Claude taraması).
3. İncelenen 10 düşen ders ve `/tr` için Google-selected canonical, user-declared canonical ile aynı (GSC-URL, 12 Kas).
4. Indexli URL sayısı 6 Kasım verisinde 200, 9 Kasım verisinde 188; "Crawled – currently not indexed" 55'ten 65'e çıktı (GSC).
5. 6–9 Kasım arasında düşen 10 dersin hiçbiri bu aralıkta yeniden taranmadı (GSC-URL).
6. 26 "Not found" kaydının tamamı Eylül 2026 taramalarına ait ve adreslerin hepsi şu an çalışıyor (GSC, Claude taraması).
7. PDF'ler Google tarama isteklerinin %8'i; "Discovered" kuyruğunda PDF yok (GSC).
8. `X-Robots-Tag: noindex` PDF'lerde işliyor: 24 PDF "Excluded by noindex" listesinde (GSC).
9. Türkçe derslerin gövdesi İngilizce derslerin kopyası değil (yerel ölçüm, 8 ders).
10. İç link yapısı tüm derslerde aynı: 180–181 dahili link (yerel ölçüm).
11. 24 Ekim, 3, 5 ve 6 Kasım deployment'ları ortak ders şablonunu, canonical/hreflang'ı, sitemap'i ve yanıt başlıklarını değiştirmedi (Git, Railway).
12. Güncel şablonla taranan en az 41 ders indexli (GSC).
13. Canlı testlerde Google sayfaları başarıyla alıyor ve render ediyor; Bootstrap CSS hatası tekrarlanmadı (GSC-Live, 12–13 Kas).
14. GSC Links raporunda kayıtlı dış bağlantı yok; Manual actions ve Security issues temiz (GSC, 12 Kas).

## Hypotheses and Unverified Findings

Aşağıdakiler kanıtlanmamıştır; karar verirken bulgu gibi kullanılmamalıdır.

| Hipotez | Lehine gözlem | Eksik kanıt |
|---|---|---|
| Index kaybı site düzeyinde düşük otoriteden (yeni alan adı, dış bağlantı yok) kaynaklanıyor | GSC'de dış bağlantı 0; sayfalar yeniden taranmadan düşüyor; düşen sayfalarda teknik kusur yok; içerik ölçümleri ayırmıyor | Google kararın nedenini bildirmiyor; nedensellik gösterilemez |
| Eylül kesintisi sitenin değerlendirmesini olumsuz etkiledi | 26 bayat 404; `/tr` 12 Eylül'den beri taranmamış | Kesinti tarihleri bağımsız doğrulanmadı; etki ölçülemiyor |
| 24 Ekim'deki yaklaşık 50 sayfalık sıçrama o günkü deployment ile ilgili | Yalnızca tarih çakışması | Çıktıda değişen tek şey CSS dosya adı |
| 11–18 Ekim şablon değişiklikleri indexli sayının 265'ten 247'ye inmesinde etkili oldu | Yalnızca tarih çakışması | Güncel şablonla taranan dersler indexli kalıyor |
| Çok uzun, kod ağırlıklı Spring dersleri (iki mini projeli) daha zor indexleniyor | Spring içinde tutarlı korelasyon | Java'da aynı örüntü yok; nedensellik yok |
| Google İngilizce sayfalara öncelik veriyor | 27 derste EN indexli, TR discovered; tersi 3 | Neden bilinmiyor |
| Çekirdek Java/Spring konuları webde çok işlendiği için indexlenmiyor | Index oranı en düşük kurslar Java ve Spring | Rakip içerik analizi yapılmadı |

Açıklanamayan noktalar: `/tr`'nin neden iki aydır yeniden taranmadığı; 24 Ekim sıçramasının nedeni; hangi sayfaların neden seçilip düşürüldüğü.

## Recommended Actions

Hiçbiri kod değişikliği gerektirmez. Hiçbiri indexlenme garantisi vermez.

1. **Search Console'dan indexleme isteği** (günlük kota sınırlıdır):
   1. `/tr` anasayfası.
   2. Gösterim almışken index kaybeden 8 sayfa: TR `scanner`, EN `java-bean-validation`, EN `wildcards`, EN `spring-boot-microservice-basics`, TR `collectors`, EN `switch`, EN `event-driven-kafka`, EN `introduction-to-mcp`.
   3. Kalan düşenler: EN `lists-and-keys`, EN `generative-ai`, EN `configuration-management`, TR `observability`.
2. **Doğal ve konuyla ilgili backlink kazanımı** (satın alınmış ya da sahte bağlantı kullanılmayacak):
   - Kendi GitHub repolarının (`react-course-projects` vb.) README'lerinden ilgili derslere link.
   - YouTube video açıklamalarından ilgili derse link.
   - dev.to, Hashnode ya da Medium'da özgün teknik yazılar; ilgili ders kaynak gösterilir.
   - Türkçe yazılım topluluklarında ve kaynak listelerinde, gerçekten ilgili olduğu yerde paylaşım.
3. **Bing Webmaster Tools kaydı** (`docs/google-seo-adsense-plan.md`'de açık): Bing'in indexleme durumu bağımsız bir karşılaştırma verir.
4. **Üçüncü taraf backlink verisi:** ücretsiz Ahrefs Webmaster Tools hesabıyla GSC Links raporunu doğrulamak.
5. **Düzenli takip:** "Monitoring Plan" bölümündeki metrikler.

## Deferred Improvements

Bu maddeler ertelendi: indexlemeyi iyileştireceklerine dair kanıt yok ve biri dışında hiçbiri bir hata değil. İleride ayrı bir kararla ele alınabilir.

| Madde | Neden ertelendi | Not |
|---|---|---|
| PDF URL'lerini `robots.txt` ile engellemek | **Yapılmayacak.** `noindex` başlığının görülmesini engeller; PDF tarama payı %8 | Karar kesin |
| Toplu ders yeniden yazımı | **Önerilmiyor.** İçerik ölçümleri indexli ve indexsiz dersleri ayırmıyor | Karar kesin |
| `ETag` / `Last-Modified` ile koşullu yanıt | Tarama verimliliğini artırabilir; indexlemeye etkisi belirsiz | `updated_at` zaten var |
| Sondaki eğik çizgili adreslere tek adımlı 301 | Ölçülen etki sıfır | Yönlendirme zinciri oluşturulmamalı |
| Cloudflare e-posta gizleme linki (404) | SEO etkisi gözlenmedi | `google-seo-adsense-plan.md`'de açık madde |
| Thymeleaf geliştirici yorumlarının HTML çıktısından kaldırılması | SEO sorunu olduğuna dair kanıt yok | **İsteğe bağlı kod temizliği.** `<!--/* ... */-->` biçimi çıktıya yazılmaz; sayfa başına yaklaşık 9 KB |
| PDF önbelleği | Google dışı botlar PDF çekiyor ama yük ölçülmedi | Yük artarsa değerlendirilir |
| 8 TR başlığın yerelleştirilmesi | Aynı başlıkla iki dil de indexli | Gerek görülmedi |
| Açıklama ve başlık kısaltma | Indexli derslerde de aynı oranda uzun | `google-seo-adsense-plan.md`'deki plan geçerli |
| Mevcut isimli bölüm atıflarını linke çevirmek | Etkisi belirsiz | Düşük maliyetli; içerik değişikliği sayılır |
| 10 derslik kontrollü içerik denemesi | İçerik değişikliği bu aşamada yapılmıyor | Aday dersler aşağıda |
| Kalıcı Googlebot erişim logu | Railway HTTP logları her deployment'ta kayboluyor | Gelecekteki araştırmayı kolaylaştırır |

Kontrollü deneme için daha önce belirlenen aday dersler (yalnızca kayıt amaçlı): `dependency-injection`, `component-scanning`, `spring-ioc-container` (EN+TR), `java-bean-validation` (EN), `scanner` (TR), `spring-mvc-testing` (EN), `transaction-management` (EN), `advanced-spring-mvc` (TR), `optional` (EN), `terminal-operations` (EN).

## Monitoring Plan

Haftada bir, aynı gün kaydedilecek metrikler (GSC):

| Metrik | Rapor | Başlangıç değeri (9 Kas 2026 verisi) |
|---|---|---|
| Indexed | Pages | 188 |
| Crawled – currently not indexed | Pages | 65 |
| Discovered – currently not indexed | Pages | 91 |
| Not found (404) | Pages | 26 |
| Excluded by noindex | Pages | 38 |
| External links | Links | 0 |
| Gösterim / tıklama (28 gün) | Performance | 369 / 2 |
| Ortalama konum (28 gün) | Performance | 14,8 |
| Toplam tarama isteği, Discovery payı | Settings → Crawl stats | 550, %2 |

Ek kontroller:

- İndexleme isteği gönderilen her URL'in durumu, istekten 7 ve 14 gün sonra URL Inspection ile.
- `/tr` için "Last crawl" tarihinin 12 Eylül'den ileri gidip gitmediği.
- Indexteki PDF sayısının sıfıra inip inmediği.
- Her deployment'tan sonra `deploy-check` skill'i; ortak şablon (`topic.html`, `layout.html`) değişen deployment'larda bir ders sayfası için canlı URL testi.

Yeniden araştırma eşikleri:

- Indexli sayı 4 hafta boyunca düşmeye devam ederse.
- Crawl stats'ta 5xx ya da 404 payı %1'i aşarsa.
- Canlı URL testinde kaynak yükleme hatası tekrarlanırsa.
- Bir sayfada Google-selected canonical, user-declared canonical'dan farklı çıkarsa.

## Final Assessment

Kaydedilen kararlar:

1. **Teknik SEO açısından doğrulanmış kritik bir indexleme hatası bulunmadı.**
2. **Ortak ders şablonunun indexlenmeyi engellediğine dair kanıt yok.**
3. **Toplu ders yeniden yazımı önerilmiyor.**
4. **PDF `robots.txt` engellemesi yapılmayacak.**
5. **Gereksiz teknik SEO değişiklikleri ertelendi** ("Deferred Improvements").
6. **Backlink kazanımı ve organik görünürlük geliştirme öncelikli çalışma alanlarıdır.**
7. **Search Console indexleme ve performans metrikleri düzenli takip edilecek** ("Monitoring Plan").
8. **Thymeleaf geliştirici yorumlarının HTML çıktısından kaldırılması isteğe bağlı kod temizliği olarak değerlendirilecek.**

Değerlendirme: site teknik olarak Google'a açık, taranabilir ve indexlenebilir durumda. Index kaybı gerçek ve sürüyor, ancak eldeki verilerle sayfa düzeyinde bir teknik ya da içerik kusuruna bağlanamıyor. En güçlü açıklama adayı site düzeyindeki sinyallerin zayıflığıdır; bu bir hipotezdir. Önerilen adımların hiçbiri indexlenmeyi garanti etmez; etkileri "Monitoring Plan"daki metriklerle izlenecektir. Teknik araştırma bu noktada tamamlanmış kabul edilmiştir.
