"""OMNI research-first lookups (Phase 8): current facts from the live web.

No API key and no third-party packages: results come from DuckDuckGo's HTML
results plus keyword matches against the same public RSS news feeds the
startup briefing uses. Anything that fails is skipped — an empty result is
reported honestly by the caller ("পাইনি"), never filled with invented facts.
"""
from __future__ import annotations

import html as _html
import re
import urllib.parse
import urllib.request

from . import news as _news

_USER_AGENT = "Mozilla/5.0 (OMNI-PC research reader)"
_MAX_BYTES = 512 * 1024

_RESEARCH_WORDS = (
    "আজকের", "আজ", "সর্বশেষ", "এখনকার", "এখন", "বর্তমান", "দাম", "খবর",
    "আবহাওয়া", "স্কোর", "latest", "today", "current", "price", "cost",
    "news", "headline", "weather", "score", "rate",
)
_TOKEN_RE = re.compile(r"[a-z0-9]+|[\u0980-\u09FF]{3,}")


def looks_like_research(text: str) -> bool:
    """True when Sir is asking for a current/external fact rather than a
    PC action — those goals get a web research pass before the brain acts."""
    low = str(text or "").lower()
    if not low.strip():
        return False
    return any(word in low for word in _RESEARCH_WORDS)


def _tokens(text: str) -> set[str]:
    return set(_TOKEN_RE.findall(str(text or "").lower()))


def _fetch(url: str) -> str:
    req = urllib.request.Request(url, headers={"User-Agent": _USER_AGENT, "Accept": "text/html, application/rss+xml, application/xml"})
    with urllib.request.urlopen(req, timeout=5) as resp:
        return resp.read(_MAX_BYTES).decode("utf-8", "ignore")


def _host_of(link: str) -> str:
    try:
        host = (urllib.parse.urlsplit(link).hostname or "").lower()
    except Exception:
        host = ""
    return host[4:] if host.startswith("www.") else host


def _unwrap_ddg_link(href: str) -> str:
    href = _html.unescape(str(href or "")).strip()
    if href.startswith("//"):
        href = "https:" + href
    try:
        qs = urllib.parse.parse_qs(urllib.parse.urlsplit(href).query)
        if qs.get("uddg"):
            return qs["uddg"][0]
    except Exception:
        pass
    return href


def parse_duckduckgo_html(html_text: str, limit: int = 5) -> list[dict]:
    """Extract (title, link, snippet) rows from a DuckDuckGo HTML results
    page. Pure string work — never raises on odd markup, and tolerant of
    attribute order inside the result anchors."""
    text = str(html_text or "")
    rows: list[tuple[str, str]] = []
    for m in re.finditer(r'<a[^>]*class="result__a"[^>]*>', text, flags=re.S):
        href_m = re.search(r'href="([^"]+)"', m.group(0))
        close = text.find("</a>", m.end())
        if href_m and close != -1:
            rows.append((href_m.group(1), text[m.end():close]))
    snippets = re.findall(r'class="result__snippet"[^>]*>(.*?)</a>', text, flags=re.S)
    out: list[dict] = []
    for i, (href, raw_title) in enumerate(rows[:max(1, limit)]):
        title = _news.clean_text(raw_title, 220)
        if not title:
            continue
        link = _unwrap_ddg_link(href)
        snippet = _news.clean_text(snippets[i], 220) if i < len(snippets) else ""
        out.append({"title": title, "source": _host_of(link) or "web", "link": link,
                    "snippet": snippet, "published": ""})
    return out


def _news_matches(query: str, fetcher, feeds, limit: int) -> list[dict]:
    wanted = _tokens(query)
    if not wanted:
        return []
    out: list[dict] = []
    for feed in feeds or []:
        url = str(feed.get("url", "")).strip()
        if not url:
            continue
        try:
            xml_text = fetcher(url) if fetcher else _fetch(url)
        except Exception:
            continue
        for item in _news.parse_feed(xml_text, str(feed.get("source", ""))):
            hay = _tokens(f"{item.get('title', '')} {item.get('summary', '')}")
            if wanted & hay:
                out.append({"title": item["title"], "source": item["source"], "link": item.get("link", ""),
                            "snippet": item.get("summary", ""), "published": item.get("published", "")})
                if len(out) >= limit:
                    return out
    return out


def research(query: str, limit: int = 5, fetcher=None, feeds=None) -> list[dict]:
    """Search the live web for `query`. News-feed matches come first (they
    carry clean source names), then general web results; duplicates by link
    or normalised title are dropped. `fetcher(url) -> text` is injectable
    for tests. Returns [] when nothing trustworthy is found."""
    limit = max(1, int(limit or 5))
    findings: list[dict] = []
    seen_keys: set[str] = set()

    def _add(item: dict) -> None:
        key = _news.news_key(item)
        if key in seen_keys or len(findings) >= limit:
            return
        seen_keys.add(key)
        findings.append({k: str(item.get(k, "") or "") for k in ("title", "source", "link", "snippet", "published")})

    for item in _news_matches(query, fetcher, feeds if feeds else _news.DEFAULT_FEEDS, limit):
        _add(item)
    if len(findings) < limit:
        url = "https://html.duckduckgo.com/html/?q=" + urllib.parse.quote_plus(str(query or ""))
        try:
            page = fetcher(url) if fetcher else _fetch(url)
            for item in parse_duckduckgo_html(page, limit):
                _add(item)
        except Exception:
            pass
    return findings


def format_findings(findings: list[dict]) -> str:
    """One-line-per-finding text for the brain's history (source always
    attached so the reply can cite it). Empty when nothing was found."""
    lines = []
    for f in findings or []:
        title = str(f.get("title", "")).strip()
        if not title:
            continue
        snippet = str(f.get("snippet", "")).strip()[:160]
        source = str(f.get("source", "") or "web").strip()
        lines.append(f"{title} ({source})" + (f": {snippet}" if snippet else ""))
    return " | ".join(lines)
