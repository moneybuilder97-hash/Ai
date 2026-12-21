"""OMNI startup news (Phase 7): Top-5 headlines from public RSS feeds.

Stdlib only (urllib + ElementTree) — no API key and no third-party packages.
Feeds are tried in order and failures are skipped silently: if nothing can be
fetched, the caller gets an empty list and OMNI honestly says it found no news
instead of inventing headlines. Items already shown in earlier runs are
remembered in pc/omni_news_seen.json so the same headline is not repeated.
"""
from __future__ import annotations

import html
import json
import os
import re
import urllib.parse
import urllib.request
import xml.etree.ElementTree as Etree
from concurrent.futures import ThreadPoolExecutor

DEFAULT_FEEDS = [
    {"source": "বিবিসি বাংলা", "url": "https://feeds.bbci.co.uk/bangla/rss.xml"},
    {"source": "প্রথম আলো", "url": "https://www.prothomalo.com/rss.xml"},
    {"source": "আল জাজিরা", "url": "https://www.aljazeera.com/xml/rss/all.xml"},
]
_USER_AGENT = "Mozilla/5.0 (OMNI-PC startup news reader)"
_MAX_BYTES = 512 * 1024
_TAG_RE = re.compile(r"<[^>]+>")
_WS_RE = re.compile(r"\s+")


def _default_seen_path() -> str:
    override = os.environ.get("OMNI_NEWS_SEEN_FILE")
    if override:
        return override
    from . import config  # lazy, mirrors task_memory

    return os.path.join(config.PC_DIR, "omni_news_seen.json")


def clean_text(raw: str, limit: int = 180) -> str:
    text = html.unescape(str(raw or ""))
    text = _TAG_RE.sub(" ", text)
    text = _WS_RE.sub(" ", text).strip()
    return text[:limit].strip()


def _canon_link(link: str) -> str:
    link = str(link or "").strip()
    if not link:
        return ""
    try:
        parts = urllib.parse.urlsplit(link)
        path = (parts.path or "").strip().lower().rstrip("/")
        return f"{parts.scheme.lower()}://{(parts.hostname or '').lower()}{path}"
    except Exception:
        return link.lower()


def news_key(item: dict) -> str:
    """Stable identity for dedupe: canonical link when present, else the
    normalised title (lowercase, punctuation removed, spaces collapsed)."""
    link = _canon_link(item.get("link", ""))
    if link:
        return "u:" + link
    title = re.sub(r"[^\w\u0980-\u09FF]+", " ", str(item.get("title", "")).lower(), flags=re.UNICODE)
    return "t:" + _WS_RE.sub(" ", title).strip()


def _local(tag: str) -> str:
    return tag.rsplit("}", 1)[-1].lower() if isinstance(tag, str) else ""


def _child_text(elem, names) -> str:
    wanted = set(names)
    for child in list(elem):
        if _local(child.tag) in wanted:
            return (child.text or "").strip()
    return ""


def parse_feed(xml_text: str, source: str = "") -> list[dict]:
    """Parse an RSS or Atom document into headline dicts. Never raises."""
    try:
        root = Etree.fromstring(xml_text)
    except Exception:
        return []
    items: list[dict] = []
    for elem in root.iter():
        kind = _local(elem.tag)
        if kind not in ("item", "entry"):
            continue
        title = clean_text(_child_text(elem, ("title",)), 220)
        if not title:
            continue
        link = _child_text(elem, ("link", "guid"))
        if not link:
            for child in list(elem):
                if _local(child.tag) == "link":
                    href = child.get("href") or (child.text or "").strip()
                    rel = (child.get("rel") or "alternate").lower()
                    if href and rel in ("alternate", ""):
                        link = href.strip()
                        break
        items.append({
            "title": title,
            "source": str(source or "সংবাদ মাধ্যম"),
            "link": clean_text(link, 400),
            "published": clean_text(_child_text(elem, ("pubdate", "published", "updated", "date")), 60),
            "summary": clean_text(_child_text(elem, ("description", "summary", "content")), 180),
        })
    return items


def _fetch_url(url: str) -> str:
    req = urllib.request.Request(url, headers={"User-Agent": _USER_AGENT, "Accept": "application/rss+xml, application/xml, text/xml"})
    with urllib.request.urlopen(req, timeout=6) as resp:
        return resp.read(_MAX_BYTES).decode("utf-8", "ignore")


def _load_seen(seen_path) -> tuple[list[str], set[str]]:
    if seen_path is False:
        return [], set()
    path = seen_path or _default_seen_path()
    try:
        with open(path, encoding="utf-8") as f:
            raw = json.load(f)
        keys = [str(k) for k in raw if isinstance(k, str)] if isinstance(raw, list) else []
    except Exception:
        keys = []
    return keys[-300:], set(keys)


def _save_seen(old_keys: list[str], new_keys: list[str], seen_path) -> None:
    if seen_path is False or not new_keys:
        return
    path = seen_path or _default_seen_path()
    merged = (old_keys + [k for k in new_keys if k not in old_keys])[-300:]
    try:
        parent = os.path.dirname(os.path.abspath(path))
        os.makedirs(parent, exist_ok=True)
        tmp = path + ".tmp"
        with open(tmp, "w", encoding="utf-8") as f:
            json.dump(merged, f, ensure_ascii=False)
        os.replace(tmp, path)
    except Exception:
        pass


def fetch_top_news(limit: int = 5, feeds=None, seen_path=None, fetcher=None) -> list[dict]:
    """Fetch the top headlines, interleaving sources and skipping anything
    already shown before. `fetcher(url) -> xml str` is injectable for tests;
    `seen_path=False` disables the persistent seen-store entirely."""
    limit = max(1, int(limit or 5))
    feeds = list(feeds) if feeds else list(DEFAULT_FEEDS)
    old_keys, seen = _load_seen(seen_path)
    # Fetch all feeds in PARALLEL: headlines must be on screen the moment
    # the app opens, not after three sequential 6s network waits. Results
    # are collected in feed order, so interleave/dedupe stay deterministic.
    def _fetch_feed(feed):
        url = str(feed.get("url", "")).strip()
        source = str(feed.get("source", "")).strip()
        if not url:
            return None
        try:
            xml_text = fetcher(url) if fetcher else _fetch_url(url)
        except Exception:
            return None  # one dead feed must never stop the others
        return (source, xml_text)

    grouped: list[list[dict]] = []
    local_seen: set[str] = set()
    with ThreadPoolExecutor(max_workers=max(1, len(feeds))) as _ex:
        fetched = list(_ex.map(_fetch_feed, feeds))
    for entry in fetched:
        if not entry:
            continue
        source, xml_text = entry
        fresh: list[dict] = []
        for item in parse_feed(xml_text, source):
            key = news_key(item)
            if key in seen or key in local_seen:
                continue
            local_seen.add(key)
            item["_key"] = key
            fresh.append(item)
        if fresh:
            grouped.append(fresh)
    picked: list[dict] = []
    while len(picked) < limit:
        progressed = False
        for group in grouped:
            if group and len(picked) < limit:
                picked.append(group.pop(0))
                progressed = True
        if not progressed:
            break
    new_keys = [str(it.pop("_key", "")) for it in picked]
    for group in grouped:  # items not picked stay unseen for the next run
        for it in group:
            it.pop("_key", None)
    _save_seen(old_keys, [k for k in new_keys if k], seen_path)
    return picked
