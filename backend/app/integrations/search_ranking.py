import difflib
import math
import re
import unicodedata
from dataclasses import dataclass
from typing import Any

# Version/noise indicators demoted unless the user explicitly searched for them.
_VERSION_NOISE_PHRASES = (
    "audio teaser",
    "teaser",
    "ringtone",
    "ring tune",
    "karaoke",
    "instrumental",
    "8d audio",
    "slowed",
    "reverb",
    "lofi",
    "lo fi",
    "sped up",
    "dialogue",
    "cover version",
    "tribute to",
    "karaoke version",
)
_VERSION_NOISE_TOKENS = {
    "teaser",
    "ringtone",
    "karaoke",
    "instrumental",
    "8d",
    "slowed",
    "reverb",
    "lofi",
    "dialogue",
    "remix",
    "reprise",
    "dj",
}
_MASHUP_NOISE_TOKENS = {"mashup", "medley", "nonstop"}
_COMPILATION_NOISE_PHRASES = (
    "world music day",
    "best of bollywood",
    "all time best",
    "hit love songs collection",
    "non stop",
    "jukebox",
    "collection",
)
_ARTIST_SPAM_TOKENS = {"rr", "fan", "club", "hits", "tribute", "karaoke", "dj"}
_PAREN_FROM_RE = re.compile(r'\s*[\(\[]\s*from\s+["\']?[^"\'\)\]]+["\']?\s*[\)\]]\s*', re.IGNORECASE)
_PAREN_ANY_RE = re.compile(r'\s*[\(\[][^\)\]]+[\)\]]\s*')
_FEAT_RE = re.compile(r'\s*[\(\[]?(?:feat\.?|ft\.?)\s+[^\)\]]+[\)\]]?', re.IGNORECASE)
_NON_ALNUM_RE = re.compile(r"[^a-z0-9\s]+")
_MULTI_SPACE_RE = re.compile(r"\s+")


def normalize_search_text(value: str | None) -> str:
    """Lowercase, fold accents/diacritics, strip punctuation, and collapse whitespace."""
    if not value:
        return ""
    decomposed = unicodedata.normalize("NFKD", str(value))
    ascii_folded = "".join(ch for ch in decomposed if not unicodedata.combining(ch))
    lowered = ascii_folded.lower().replace("'", "").replace("’", "")
    cleaned = _NON_ALNUM_RE.sub(" ", lowered)
    return _MULTI_SPACE_RE.sub(" ", cleaned).strip()


def compact_search_text(value: str | None) -> str:
    return normalize_search_text(value).replace(" ", "")


def tokenize(norm_text: str) -> list[str]:
    if not norm_text:
        return []
    return [tok for tok in norm_text.split(" ") if tok]


def clean_main_title(title: str | None) -> str:
    """Extract core song/album title without trailing '(From "Movie")' or '[...]' qualifiers."""
    if not title:
        return ""
    stripped = _PAREN_FROM_RE.sub(" ", title)
    stripped = _FEAT_RE.sub(" ", stripped)
    stripped = _PAREN_ANY_RE.sub(" ", stripped)
    return normalize_search_text(stripped)


def split_artists(artist_str: str | None) -> list[str]:
    if not artist_str:
        return []
    return [norm for part in str(artist_str).split(",") if (norm := normalize_search_text(part))]


def _to_float(val: Any) -> float:
    if val is None or val == "":
        return 0.0
    try:
        return float(val)
    except (TypeError, ValueError):
        return 0.0


def _ordered_token_ratio(q_tokens: list[str], target_tokens: list[str]) -> bool:
    if len(q_tokens) < 2 or not target_tokens:
        return False
    it = iter(target_tokens)
    return all(tok in it for tok in q_tokens)


def _fuzzy_similarity(a: str, b: str) -> float:
    if not a or not b:
        return 0.0
    return difflib.SequenceMatcher(None, a, b).ratio()


def _best_token_fuzzy(q_tokens: list[str], target_tokens: list[str]) -> float:
    if not q_tokens or not target_tokens:
        return 0.0
    total = 0.0
    for qt in q_tokens:
        if qt in target_tokens:
            total += 1.0
            continue
        best = max((_fuzzy_similarity(qt, tt) for tt in target_tokens), default=0.0)
        if best >= 0.72:
            total += best
    return total / len(q_tokens)


@dataclass
class SearchCandidate:
    item: dict[str, Any]
    entity_type: str  # "track" | "album" | "artist"
    from_autosuggest_mix: bool = False
    from_autosuggest: bool = False
    upstream_rank: int = 0
    corrected_query: str | None = None


def _score_against_query(
    q_norm: str,
    q_tokens: list[str],
    q_compact: str,
    cand: SearchCandidate,
) -> tuple[float, int]:
    """Return (text_relevance_score, matched_token_count) for a single query form."""
    item = cand.item
    raw_title = str(item.get("ti") or item.get("title") or item.get("name") or "")
    raw_artist = str(item.get("sti") or item.get("artists") or "")
    # Gaana sets sti='Artist' on artist search rows
    if cand.entity_type == "artist" and raw_artist.strip().lower() == "artist":
        raw_artist = ""
    raw_seo = str(item.get("seo") or item.get("seokey") or "").replace("-", " ")

    title_norm = normalize_search_text(raw_title)
    title_clean = clean_main_title(raw_title) or title_norm
    title_tokens = tokenize(title_norm)
    title_token_set = set(title_tokens)

    artist_list = split_artists(raw_artist)
    artist_norm = " ".join(artist_list)
    artist_tokens = tokenize(artist_norm)
    artist_token_set = set(artist_tokens)

    seo_norm = normalize_search_text(raw_seo)
    seo_token_set = set(tokenize(seo_norm))

    combined_token_set = title_token_set | artist_token_set | seo_token_set

    matched_title = sum(1 for tok in q_tokens if tok in title_token_set)
    matched_artist = sum(1 for tok in q_tokens if tok in artist_token_set)
    matched_combined = sum(1 for tok in q_tokens if tok in combined_token_set)

    score = 0.0
    if cand.entity_type == "artist":
        if title_norm == q_norm or title_clean == q_norm:
            score += 700.0
        elif q_compact and compact_search_text(title_clean) == q_compact:
            score += 650.0
        elif title_norm.startswith(q_norm + " ") or title_clean.startswith(q_norm + " "):
            score += 480.0
        elif title_norm.startswith(q_norm):
            score += 430.0
        elif f" {q_norm} " in f" {title_norm} ":
            score += 360.0

        if q_tokens:
            ratio = matched_title / len(q_tokens)
            score += 320.0 * ratio
            if matched_title == len(q_tokens):
                score += 90.0
                if _ordered_token_ratio(q_tokens, title_tokens):
                    score += 35.0
            else:
                fuzzy = _best_token_fuzzy(q_tokens, title_tokens)
                if fuzzy >= 0.72:
                    score += 170.0 * fuzzy
        # Demote short-suffix lookalike accounts (e.g. "Arijit Singh RR")
        extra_tokens = title_token_set - set(q_tokens)
        if extra_tokens & _ARTIST_SPAM_TOKENS and not (set(q_tokens) & _ARTIST_SPAM_TOKENS):
            score -= 85.0
        return score, matched_title

    # Scale exact title bonus smoothly by track authority (prevents 0-play obscure covers
    # or DJ mashups from burying canonical hits or major soundtrack albums).
    cand_boost = _to_float(item.get("boostValue"))
    cand_hf = item.get("hf") in (1, "1", True)
    authority_factor = 1.0 if (cand_hf or cand_boost >= 80.0) else (0.72 if cand_boost >= 45.0 else 0.55)

    # Track or Album scoring
    title_exact = title_clean == q_norm or title_norm == q_norm
    title_compact_exact = bool(q_compact) and compact_search_text(title_clean) == q_compact
    if title_exact:
        score += 620.0 * authority_factor
    elif title_compact_exact:
        score += 560.0 * authority_factor
    elif title_clean.startswith(q_norm + " ") or title_norm.startswith(q_norm + " "):
        # If query actually matched an artist word-for-word, don't let "Arijit Singh Mashup"
        # inflate over real Arijit Singh songs cleanly matching artist.
        starts_weight = 0.65 if (title_token_set & _MASHUP_NOISE_TOKENS) else 1.0
        score += 440.0 * starts_weight
    elif title_clean.startswith(q_norm) or title_norm.startswith(q_norm):
        score += 390.0
    elif f" {q_norm} " in f" {title_norm} ":
        score += 340.0

    if q_tokens:
        t_ratio = matched_title / len(q_tokens)
        score += 260.0 * t_ratio
        if matched_title == len(q_tokens) and len(q_tokens) > 1:
            score += 90.0
            if _ordered_token_ratio(q_tokens, title_tokens):
                score += 40.0

    # Artist / contributor match (crucial for searches like "arijit singh" or "arijit kesariya")
    if artist_list:
        if q_norm in artist_list or artist_norm == q_norm:
            score += 540.0
        elif any(a.startswith(q_norm + " ") or a == q_norm for a in artist_list):
            score += 420.0
        elif q_norm in artist_norm:
            score += 310.0

    if q_tokens:
        a_ratio = matched_artist / len(q_tokens)
        score += 260.0 * a_ratio
        if len(q_tokens) >= 2 and matched_combined == len(q_tokens) and matched_title > 0 and matched_artist > 0:
            # Multi-concept query matching BOTH song/album and artist (e.g. "arijit kesariya")
            score += 220.0
        elif matched_combined == len(q_tokens) and matched_title < len(q_tokens) and matched_artist < len(q_tokens):
            score += 130.0

        # Typo / partial prefix tolerance
        if matched_combined == 0:
            fuzzy_title = _fuzzy_similarity(q_norm, title_clean)
            fuzzy_tokens = max(
                _best_token_fuzzy(q_tokens, title_tokens),
                _best_token_fuzzy(q_tokens, artist_tokens),
            )
            best_fuzzy = max(fuzzy_title, fuzzy_tokens)
            if best_fuzzy >= 0.72:
                score += 175.0 * best_fuzzy
                matched_combined = max(1, int(round(best_fuzzy * len(q_tokens))))

    return score, matched_combined


def score_search_candidate(
    query: str,
    cand: SearchCandidate,
    *,
    preferred_languages: set[str] | None = None,
) -> float:
    """
    Compute final ranking score combining exact/fuzzy text relevance, Gaana's
    popularity signals (hf, boostValue, scoreF), autosuggest verification, and
    hygiene penalties for covers/teasers/unrelated compilations.
    """
    item = cand.item
    q_norm = normalize_search_text(query)
    q_tokens = tokenize(q_norm)
    q_compact = q_norm.replace(" ", "")

    text_score, matched_count = _score_against_query(q_norm, q_tokens, q_compact, cand)

    corr_norm = normalize_search_text(cand.corrected_query)
    if corr_norm and corr_norm != q_norm:
        c_tokens = tokenize(corr_norm)
        c_score, c_matched = _score_against_query(corr_norm, c_tokens, corr_norm.replace(" ", ""), cand)
        # Keep corrected-query matches high while letting exact raw-query matches edge ahead.
        if c_score * 0.95 > text_score:
            text_score = c_score * 0.95
            matched_count = max(matched_count, c_matched)

    raw_title = str(item.get("ti") or item.get("title") or item.get("name") or "")
    title_norm = normalize_search_text(raw_title)
    title_token_set = set(tokenize(title_norm))
    q_token_set = set(q_tokens)

    boost = _to_float(item.get("boostValue"))
    score_f = _to_float(item.get("scoreF"))
    hit_flag = item.get("hf") in (1, "1", True)

    is_compilation = cand.entity_type == "album" and any(
        phrase in title_norm and phrase not in q_norm for phrase in _COMPILATION_NOISE_PHRASES
    )

    if matched_count == 0:
        # Upstream returned an item via collaborative filtering (e.g. "Aashiqui 2" album for "Tum Hi Ho").
        # Only reward if Gaana's autosuggest promoted it with strong popularity and it is not a generic compilation.
        if cand.from_autosuggest and boost >= 115.0 and not is_compilation:
            text_score += 170.0
        else:
            text_score -= 360.0

    if is_compilation and matched_count == 0:
        text_score -= 140.0

    # Popularity & hit signals
    pop_score = 0.0
    if hit_flag:
        pop_score += 170.0
    pop_score += min(max(boost, 0.0), 220.0) * 1.15
    if score_f > 0:
        pop_score += min(math.log10(max(score_f, 1.0)) * 14.0, 100.0)
    if cand.from_autosuggest_mix and (matched_count > 0 or boost >= 115.0):
        pop_score += 55.0

    # Version noise penalty unless user explicitly requested that version
    version_penalty = 0.0
    if cand.entity_type in ("track", "album"):
        if (title_token_set & _MASHUP_NOISE_TOKENS) and not (q_token_set & _MASHUP_NOISE_TOKENS):
            version_penalty += 220.0
        for phrase in _VERSION_NOISE_PHRASES:
            if phrase in title_norm and phrase not in q_norm:
                version_penalty += 120.0
                break
        else:
            unwanted_tokens = (title_token_set & _VERSION_NOISE_TOKENS) - q_token_set
            if unwanted_tokens:
                version_penalty += 105.0

    # Subtle language affinity tie-breaker if user preference is known
    lang_bonus = 0.0
    if preferred_languages:
        item_lang = str(item.get("language") or "").strip().lower()
        if item_lang and item_lang in preferred_languages:
            lang_bonus = 18.0

    rank_tiebreaker = max(0, 30 - cand.upstream_rank) * 0.8
    return text_score + pop_score + lang_bonus + rank_tiebreaker - version_penalty


def select_intent_for_query(
    query: str,
    *,
    artist_names: list[str],
    song_titles: list[str],
    album_titles: list[str],
) -> str:
    """Helpful helper for tests/analytics to classify likely entity intent."""
    q_norm = normalize_search_text(query)
    if not q_norm:
        return "all"
    for name in artist_names:
        if normalize_search_text(name) == q_norm:
            return "artists"
    for title in song_titles:
        if clean_main_title(title) == q_norm:
            return "songs"
    for title in album_titles:
        if clean_main_title(title) == q_norm:
            return "albums"
    return "all"


def merge_and_rank_candidates(
    query: str,
    *,
    primary_items: list[dict[str, Any]],
    autosuggest_groups: list[dict[str, Any]] | None = None,
    entity_type: str,
    corrected_query: str | None = None,
    limit: int = 20,
    preferred_languages: set[str] | None = None,
) -> list[dict[str, Any]]:
    """
    Merge raw secType results with Gaana autosuggest items for `entity_type`
    ('Track' | 'Album' | 'Artist'), deduplicate identical recordings, and rank.
    """
    target_ty = {"track": "Track", "album": "Album", "artist": "Artist"}[entity_type]
    by_seo: dict[str, SearchCandidate] = {}

    for idx, item in enumerate(primary_items):
        if not isinstance(item, dict):
            continue
        seo = str(item.get("seo") or item.get("seokey") or item.get("id") or "").strip()
        if not seo:
            continue
        if seo not in by_seo:
            by_seo[seo] = SearchCandidate(
                item=item,
                entity_type=entity_type,
                upstream_rank=idx,
                corrected_query=corrected_query,
            )

    if autosuggest_groups:
        for group in autosuggest_groups:
            if not isinstance(group, dict):
                continue
            grp_ty = str(group.get("ty") or "")
            is_mix = grp_ty.lower() == "mix"
            for idx, item in enumerate(group.get("gd") or []):
                if not isinstance(item, dict):
                    continue
                item_ty = str(item.get("ty") or grp_ty)
                if item_ty != target_ty:
                    continue
                seo = str(item.get("seo") or item.get("seokey") or item.get("id") or "").strip()
                if not seo:
                    continue
                existing = by_seo.get(seo)
                if existing is not None:
                    existing.from_autosuggest = True
                    if is_mix:
                        existing.from_autosuggest_mix = True
                else:
                    by_seo[seo] = SearchCandidate(
                        item=item,
                        entity_type=entity_type,
                        from_autosuggest_mix=is_mix,
                        from_autosuggest=True,
                        upstream_rank=idx + 1,
                        corrected_query=corrected_query,
                    )

    scored = [
        (
            score_search_candidate(
                query,
                cand,
                preferred_languages=preferred_languages,
            ),
            cand,
        )
        for cand in by_seo.values()
    ]
    scored.sort(key=lambda pair: pair[0], reverse=True)

    # Deduplicate identical canonical duplicates (e.g. duplicate uploads of same title + artist)
    results: list[dict[str, Any]] = []
    seen_canonical: set[tuple[str, str]] = set()
    for _score, cand in scored:
        item = cand.item
        raw_title = str(item.get("ti") or item.get("title") or item.get("name") or "")
        raw_artist = str(item.get("sti") or item.get("artists") or "")
        if entity_type == "artist":
            dedupe_key = (normalize_search_text(raw_title), "")
        else:
            t_clean = clean_main_title(raw_title) or normalize_search_text(raw_title)
            a_norm = " ".join(sorted(split_artists(raw_artist)))
            dedupe_key = (t_clean, a_norm) if t_clean else (str(item.get("seo") or ""), "")
        if dedupe_key[0] and dedupe_key in seen_canonical:
            continue
        if dedupe_key[0]:
            seen_canonical.add(dedupe_key)
        results.append(item)
        if len(results) >= limit:
            break

    return results
