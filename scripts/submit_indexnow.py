#!/usr/bin/env python3
"""Canlı LearnForgeX URL'lerini IndexNow (Bing, DuckDuckGo, Copilot, Yandex vb.) API'sine bildirir.

Örnekler:
  python3 scripts/submit_indexnow.py --dry-run
  python3 scripts/submit_indexnow.py                        # sitemap.xml'deki tüm canlı URL'ler
  python3 scripts/submit_indexnow.py --slug try-with-resources
  python3 scripts/submit_indexnow.py --url https://www.learnforgex.com/en/privacy
"""

from __future__ import annotations

import argparse
import json
import re
import sys
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path

DEFAULT_BASE = "https://www.learnforgex.com"
INDEXNOW_ENDPOINT = "https://api.indexnow.org/indexnow"
USER_AGENT = "LearnForgeX-IndexNow/1.0 (+https://www.learnforgex.com)"
KEY_FILE_PATTERN = re.compile(r"^[0-9a-f]{32}\.txt$")
MAX_URLS_PER_BATCH = 10000

REPO_ROOT = Path(__file__).resolve().parent.parent
STATIC_DIR = REPO_ROOT / "src" / "main" / "resources" / "static"


def discover_local_key() -> str:
    candidates = [p for p in STATIC_DIR.iterdir() if p.is_file() and KEY_FILE_PATTERN.match(p.name)]
    if len(candidates) != 1:
        raise RuntimeError(
            f"{STATIC_DIR} altında tam bir adet 32-hex IndexNow anahtar dosyası bekleniyordu, "
            f"bulunan: {[p.name for p in candidates]}"
        )
    key_from_name = candidates[0].stem
    key_from_body = candidates[0].read_text(encoding="utf-8").strip()
    if key_from_name != key_from_body:
        raise RuntimeError(f"Anahtar dosya adı ({key_from_name}) ile içeriği ({key_from_body}) eşleşmiyor.")
    return key_from_name


def http_get_text(url: str) -> tuple[int, str]:
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    with urllib.request.urlopen(req, timeout=20) as resp:
        return resp.status, resp.read().decode("utf-8")


def fetch_sitemap_urls(base: str) -> list[str]:
    sitemap_url = f"{base}/sitemap.xml"
    status, xml = http_get_text(sitemap_url)
    if status != 200:
        raise RuntimeError(f"{sitemap_url} HTTP {status} döndürdü.")
    locs = re.findall(r"<loc>(.*?)</loc>", xml)
    seen: set[str] = set()
    ordered: list[str] = []
    for url in locs:
        cleaned = url.strip()
        if cleaned and cleaned not in seen:
            seen.add(cleaned)
            ordered.append(cleaned)
    return ordered


def verify_live_key(base: str, key: str) -> str:
    key_url = f"{base}/{key}.txt"
    try:
        status, body = http_get_text(key_url)
    except urllib.error.HTTPError as err:
        raise RuntimeError(
            f"Canlı anahtar dosyası doğrulanamadı ({key_url} -> HTTP {err.code}). "
            f"Önce anahtar dosyasının canlıya deploy edildiğinden emin olun."
        ) from err
    if status != 200 or body.strip() != key:
        raise RuntimeError(f"Canlı anahtar dosyası beklenen içeriği döndürmedi: {key_url} (HTTP {status})")
    return key_url


def resolve_target_urls(base: str, slugs: list[str] | None, explicit_urls: list[str] | None) -> list[str]:
    if explicit_urls:
        return list(dict.fromkeys(u.strip() for u in explicit_urls if u.strip()))

    sitemap_urls = fetch_sitemap_urls(base)
    if not slugs:
        return sitemap_urls

    sitemap_set = set(sitemap_urls)
    selected: list[str] = []
    for slug in slugs:
        clean_slug = slug.strip().strip("/")
        matched = [
            candidate
            for lang in ("en", "tr")
            for candidate in (f"{base}/{lang}/topics/{clean_slug}",)
            if candidate in sitemap_set
        ]
        if not matched:
            raise RuntimeError(f"'{clean_slug}' için canlı sitemap.xml içinde yayında URL bulunamadı.")
        for url in matched:
            if url not in selected:
                selected.append(url)
    return selected


def submit_batch(host: str, key: str, key_location: str, urls: list[str], endpoint: str) -> tuple[int, str]:
    payload = {
        "host": host,
        "key": key,
        "keyLocation": key_location,
        "urlList": urls,
    }
    data = json.dumps(payload).encode("utf-8")
    req = urllib.request.Request(
        endpoint,
        data=data,
        method="POST",
        headers={
            "Content-Type": "application/json; charset=utf-8",
            "User-Agent": USER_AGENT,
        },
    )
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            return resp.status, resp.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as err:
        detail = err.read().decode("utf-8", "replace")
        raise RuntimeError(f"IndexNow POST başarısız: HTTP {err.code} — {detail or err.reason}") from err


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--base", default=DEFAULT_BASE, help=f"Canlı site kök adresi (varsayılan: {DEFAULT_BASE})")
    parser.add_argument("--key", help="IndexNow anahtarı (verilmezse src/main/resources/static/<key>.txt okunur)")
    parser.add_argument("--slug", nargs="+", help="Yalnızca belirtilen ders slug'larının yayındaki EN/TR URL'lerini gönder")
    parser.add_argument("--url", nargs="+", help="Yalnızca belirtilen tam URL'leri gönder")
    parser.add_argument("--endpoint", default=INDEXNOW_ENDPOINT, help=f"IndexNow uç noktası (varsayılan: {INDEXNOW_ENDPOINT})")
    parser.add_argument("--dry-run", action="store_true", help="POST göndermeden anahtarı ve URL listesini kontrol et")
    parser.add_argument("--skip-live-key-check", action="store_true", help="Yalnızca --dry-run ile yerel ön kontrol için")
    args = parser.parse_args()

    if args.slug and args.url:
        print("HATA: --slug ve --url aynı anda kullanılamaz.", file=sys.stderr)
        return 2

    base = args.base.rstrip("/")
    parsed_base = urllib.parse.urlparse(base)
    host = parsed_base.netloc
    if not host:
        print(f"HATA: Geçersiz --base adresi: {base}", file=sys.stderr)
        return 2

    try:
        key = (args.key or discover_local_key()).strip()
        key_location = f"{base}/{key}.txt"
        if not (args.dry_run and args.skip_live_key_check):
            verify_live_key(base, key)
            print(f"[TAMAM] Canlı anahtar doğrulandı: {key_location}")
        else:
            print(f"[BİLGİ] Yerel anahtar okundu (canlı kontrol atlandı): {key_location}")

        urls = resolve_target_urls(base, args.slug, args.url)
        invalid = [u for u in urls if urllib.parse.urlparse(u).netloc != host]
        if invalid:
            raise RuntimeError(f"Host ({host}) ile eşleşmeyen URL(ler) var: {invalid[:3]}")
        if not urls:
            raise RuntimeError("Gönderilecek URL bulunamadı.")

        print(f"[BİLGİ] Toplam {len(urls)} URL hazır (örnek ilk 3: {', '.join(urls[:3])})")
        if args.dry_run:
            print("[DRY-RUN] IndexNow API'sine POST gönderilmedi.")
            return 0

        for start in range(0, len(urls), MAX_URLS_PER_BATCH):
            batch = urls[start : start + MAX_URLS_PER_BATCH]
            status, body = submit_batch(host, key, key_location, batch, args.endpoint)
            print(f"[TAMAM] IndexNow yanıtı: HTTP {status} ({len(batch)} URL gönderildi){' — ' + body.strip() if body.strip() else ''}")
        return 0
    except Exception as exc:
        print(f"[HATA] {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
