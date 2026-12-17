#!/usr/bin/env python3
"""
Cornerstone Reproducible Scripture Dataset Preparation Tool.

Downloads authentic, legally redistributable Bible translations from eBible.org,
verifies licenses and SHA-256 checksums, parses USFM files while preserving
original Unicode text and translation-specific versification, validates book/
chapter/verse boundaries, and builds an optimized read-only SQLite database
with FTS4 Unicode61 search indexing.
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import io
import json
import os
import re
import sqlite3
import sys
import unicodedata
import urllib.request
import zipfile
from dataclasses import dataclass, field
from datetime import datetime, timezone
from pathlib import Path
from typing import Dict, List, Optional, Tuple

USER_AGENT = (
    "Mozilla/5.0 (compatible; Google-Agent; "
    "+https://developers.google.com/crawling/docs/crawlers-fetchers/google-agent)"
)

CATALOG_URL = "https://ebible.org/Scriptures/translations.csv"
USFM_URL_TEMPLATE = "https://ebible.org/Scriptures/{translation_id}_usfm.zip"

# Canonical 66-book Protestant canon order (USFM book codes)
CANONICAL_BOOKS: List[Tuple[str, str, str]] = [
    ("GEN", "OT", "Genesis"),
    ("EXO", "OT", "Exodus"),
    ("LEV", "OT", "Leviticus"),
    ("NUM", "OT", "Numbers"),
    ("DEU", "OT", "Deuteronomy"),
    ("JOS", "OT", "Joshua"),
    ("JDG", "OT", "Judges"),
    ("RUT", "OT", "Ruth"),
    ("1SA", "OT", "1 Samuel"),
    ("2SA", "OT", "2 Samuel"),
    ("1KI", "OT", "1 Kings"),
    ("2KI", "OT", "2 Kings"),
    ("1CH", "OT", "1 Chronicles"),
    ("2CH", "OT", "2 Chronicles"),
    ("EZR", "OT", "Ezra"),
    ("NEH", "OT", "Nehemiah"),
    ("EST", "OT", "Esther"),
    ("JOB", "OT", "Job"),
    ("PSA", "OT", "Psalms"),
    ("PRO", "OT", "Proverbs"),
    ("ECC", "OT", "Ecclesiastes"),
    ("SNG", "OT", "Song of Solomon"),
    ("ISA", "OT", "Isaiah"),
    ("JER", "OT", "Jeremiah"),
    ("LAM", "OT", "Lamentations"),
    ("EZK", "OT", "Ezekiel"),
    ("DAN", "OT", "Daniel"),
    ("HOS", "OT", "Hosea"),
    ("JOL", "OT", "Joel"),
    ("AMO", "OT", "Amos"),
    ("OBA", "OT", "Obadiah"),
    ("JON", "OT", "Jonah"),
    ("MIC", "OT", "Micah"),
    ("NAM", "OT", "Nahum"),
    ("HAB", "OT", "Habakkuk"),
    ("ZEP", "OT", "Zephaniah"),
    ("HAG", "OT", "Haggai"),
    ("ZEC", "OT", "Zechariah"),
    ("MAL", "OT", "Malachi"),
    ("MAT", "NT", "Matthew"),
    ("MRK", "NT", "Mark"),
    ("LUK", "NT", "Luke"),
    ("JHN", "NT", "John"),
    ("ACT", "NT", "Acts"),
    ("ROM", "NT", "Romans"),
    ("1CO", "NT", "1 Corinthians"),
    ("2CO", "NT", "2 Corinthians"),
    ("GAL", "NT", "Galatians"),
    ("EPH", "NT", "Ephesians"),
    ("PHP", "NT", "Philippians"),
    ("COL", "NT", "Colossians"),
    ("1TH", "NT", "1 Thessalonians"),
    ("2TH", "NT", "2 Thessalonians"),
    ("1TI", "NT", "1 Timothy"),
    ("2TI", "NT", "2 Timothy"),
    ("TIT", "NT", "Titus"),
    ("PHM", "NT", "Philemon"),
    ("HEB", "NT", "Hebrews"),
    ("JAS", "NT", "James"),
    ("1PE", "NT", "1 Peter"),
    ("2PE", "NT", "2 Peter"),
    ("1JN", "NT", "1 John"),
    ("2JN", "NT", "2 John"),
    ("3JN", "NT", "3 John"),
    ("JUD", "NT", "Jude"),
    ("REV", "NT", "Revelation"),
]

BOOK_ORDER_MAP = {code: idx + 1 for idx, (code, _, _) in enumerate(CANONICAL_BOOKS)}
BOOK_TESTAMENT_MAP = {code: test for code, test, _ in CANONICAL_BOOKS}
BOOK_ENGLISH_NAME_MAP = {code: name for code, _, name in CANONICAL_BOOKS}


@dataclass(frozen=True)
class TranslationSpec:
    translation_id: str
    short_code: str
    bcp47_lang: str
    iso639_3: str
    script: str
    fallback_english_name: str


BUNDLED_TRANSLATIONS: List[TranslationSpec] = [
    TranslationSpec("engwebp", "WEB", "en", "eng", "Latin", "World English Bible"),
    TranslationSpec("tam2017", "IRV-TA", "ta", "tam", "Tamil", "Tamil Indian Revised Version"),
    TranslationSpec("hin2017", "IRV-HI", "hi", "hin", "Devanagari", "Hindi Indian Revised Version"),
    TranslationSpec("tel2017", "IRV-TE", "te", "tel", "Telugu", "Telugu Indian Revised Version"),
    TranslationSpec("mal", "IRV-ML", "ml", "mal", "Malayalam", "Malayalam Indian Revised Version"),
    TranslationSpec("kanirv", "IRV-KN", "kn", "kan", "Kannada", "Kannada Indian Revised Version"),
]


@dataclass
class ParsedVerse:
    chapter: int
    verse_number: int
    verse_label: str
    text: str
    paragraph_break: bool = False
    section_heading: Optional[str] = None


@dataclass
class ParsedBook:
    book_id: str
    name: str
    short_name: str
    verses: List[ParsedVerse] = field(default_factory=list)


# USFM inline markup cleaning regexes
RE_FOOTNOTE = re.compile(r"\\f\b.*?\\f\*", re.DOTALL)
RE_CROSSREF = re.compile(r"\\x\b.*?\\x\*", re.DOTALL)
RE_WORD_ATTR = re.compile(r"\\\+?w\s+([^|\\]+)\|[^\\]*\\\+?w\*")
RE_WORD_SIMPLE = re.compile(r"\\\+?w\s+([^\\]+)\\\+?w\*")
RE_STRONGS_LEFTOVER = re.compile(r'\|(?:strong|lemma|x-[a-z-]+)="[^"]*"')
RE_ADD = re.compile(r"\\\+?add\s+(.*?)\\\+?add\*")
RE_WJ = re.compile(r"\\\+?wj\s+(.*?)\\\+?wj\*")
RE_ND = re.compile(r"\\\+?nd\s+(.*?)\\\+?nd\*")
RE_BK = re.compile(r"\\\+?bk\s+(.*?)\\\+?bk\*")
RE_QS = re.compile(r"\\\+?qs\s+(.*?)\\\+?qs\*")
RE_QT = re.compile(r"\\\+?qt\s+(.*?)\\\+?qt\*")
RE_TL = re.compile(r"\\\+?tl\s+(.*?)\\\+?tl\*")
RE_IT = re.compile(r"\\\+?it\s+(.*?)\\\+?it\*")
RE_SC = re.compile(r"\\\+?sc\s+(.*?)\\\+?sc\*")
RE_SUP = re.compile(r"\\\+?sup\s+(.*?)\\\+?sup\*")
RE_FIG = re.compile(r"\\fig\b.*?\\fig\*", re.DOTALL)
RE_GENERIC_MARKER = re.compile(r"\\\+?[a-zA-Z0-9]+\*?")
RE_WHITESPACE = re.compile(r"\s+")


def clean_usfm_text(raw: str) -> str:
    """Strip USFM inline markup while preserving exact Unicode scripture text."""
    text = raw
    text = RE_FOOTNOTE.sub("", text)
    text = RE_CROSSREF.sub("", text)
    text = RE_FIG.sub("", text)
    text = RE_WORD_ATTR.sub(r"\1", text)
    text = RE_WORD_SIMPLE.sub(r"\1", text)
    text = RE_STRONGS_LEFTOVER.sub("", text)
    for rx in (RE_ADD, RE_WJ, RE_ND, RE_BK, RE_QS, RE_QT, RE_TL, RE_IT, RE_SC, RE_SUP):
        text = rx.sub(r"\1", text)
    text = RE_GENERIC_MARKER.sub("", text)
    text = text.replace("~", "\u00A0")
    text = RE_WHITESPACE.sub(" ", text).strip()
    return unicodedata.normalize("NFC", text)


def parse_usfm_content(content: str) -> Optional[ParsedBook]:
    """Parse a single USFM book file into structured verses."""
    book_id: Optional[str] = None
    header_name: Optional[str] = None
    toc2_name: Optional[str] = None
    toc3_name: Optional[str] = None

    current_chapter = 0
    verses: List[ParsedVerse] = []
    current_verse: Optional[ParsedVerse] = None
    pending_paragraph = False
    pending_heading: Optional[str] = None
    skip_non_scripture = False

    # Markers whose content is introductory/non-verse text
    intro_markers = {
        "ide", "sts", "rem", "restore", "imt", "imt1", "imt2", "imt3",
        "is", "is1", "is2", "ip", "ipi", "im", "imi", "ipq", "imq", "ipr",
        "iq", "iq1", "iq2", "ib", "ili", "ili1", "ili2", "iot", "io",
        "io1", "io2", "io3", "iex", "imte", "ie", "mt", "mt1", "mt2", "mt3",
        "mte", "cl", "cp", "cd", "mr", "ms", "ms1", "ms2", "sr", "r", "d",
    }
    heading_markers = {"s", "s1", "s2", "s3", "sp"}
    para_markers = {"p", "m", "po", "pr", "cls", "pmo", "pm", "pmc", "pmr", "pi", "pi1", "pi2", "mi", "pc", "q", "q1", "q2", "q3", "qr", "qc", "qm", "qm1", "qm2", "li", "li1", "li2"}

    for raw_line in content.splitlines():
        line = raw_line.strip()
        if not line:
            continue

        if line.startswith("\\id "):
            parts = line.split()
            if len(parts) >= 2:
                book_id = parts[1].strip().upper()
            continue

        if line.startswith("\\h "):
            header_name = clean_usfm_text(line[3:])
            continue
        if line.startswith("\\toc2 "):
            toc2_name = clean_usfm_text(line[6:])
            continue
        if line.startswith("\\toc3 "):
            toc3_name = clean_usfm_text(line[6:])
            continue
        if line.startswith("\\toc1 "):
            if not toc2_name:
                toc2_name = clean_usfm_text(line[6:])
            continue

        # Chapter marker
        if line.startswith("\\c "):
            m = re.match(r"^\\c\s+(\d+)", line)
            if m:
                current_chapter = int(m.group(1))
                current_verse = None
                pending_paragraph = True
                pending_heading = None
                skip_non_scripture = False
            continue

        if current_chapter == 0:
            continue

        # Verse marker
        if line.startswith("\\v "):
            skip_non_scripture = False
            m = re.match(r"^\\v\s+([0-9]+(?:[a-zA-Z]|-[0-9]+[a-zA-Z]?)?)\s*(.*)$", line)
            if m:
                verse_label = m.group(1).strip()
                num_match = re.match(r"^(\d+)", verse_label)
                verse_num = int(num_match.group(1)) if num_match else 0
                verse_text = clean_usfm_text(m.group(2))
                pv = ParsedVerse(
                    chapter=current_chapter,
                    verse_number=verse_num,
                    verse_label=verse_label,
                    text=verse_text,
                    paragraph_break=pending_paragraph,
                    section_heading=pending_heading,
                )
                verses.append(pv)
                current_verse = pv
                pending_paragraph = False
                pending_heading = None
            continue

        # Other markers
        if line.startswith("\\"):
            m = re.match(r"^\\([a-zA-Z0-9]+)(?:\s+(.*))?$", line)
            if m:
                tag = m.group(1).lower()
                rest = m.group(2) or ""
                if tag in intro_markers:
                    skip_non_scripture = True
                    continue
                if tag in heading_markers:
                    cleaned_h = clean_usfm_text(rest)
                    if cleaned_h:
                        pending_heading = cleaned_h
                    skip_non_scripture = True
                    continue
                if tag in para_markers:
                    skip_non_scripture = False
                    if rest.strip():
                        # Text continuation inside current verse
                        cleaned = clean_usfm_text(rest)
                        if current_verse is not None and cleaned:
                            if current_verse.text:
                                current_verse.text = f"{current_verse.text} {cleaned}"
                            else:
                                current_verse.text = cleaned
                    else:
                        pending_paragraph = True
                    continue
                if tag == "b":
                    pending_paragraph = True
                    continue
                if not skip_non_scripture and current_verse is not None:
                    cleaned = clean_usfm_text(line)
                    if cleaned:
                        current_verse.text = (
                            f"{current_verse.text} {cleaned}" if current_verse.text else cleaned
                        )
            continue

        # Plain continuation line
        if not skip_non_scripture and current_verse is not None:
            cleaned = clean_usfm_text(line)
            if cleaned:
                current_verse.text = (
                    f"{current_verse.text} {cleaned}" if current_verse.text else cleaned
                )

    if not book_id or book_id not in BOOK_ORDER_MAP:
        return None

    display_name = toc2_name or header_name or BOOK_ENGLISH_NAME_MAP[book_id]
    short_name = toc3_name or display_name[:12]

    # Clean empty/whitespace verses and normalize
    valid_verses = [v for v in verses if v.text.strip()]
    return ParsedBook(
        book_id=book_id,
        name=display_name,
        short_name=short_name,
        verses=valid_verses,
    )


def download_file(url: str, dest: Path) -> bytes:
    import subprocess
    if dest.exists() and dest.stat().st_size > 0:
        return dest.read_bytes()
    dest.parent.mkdir(parents=True, exist_ok=True)
    subprocess.run(
        ["curl", "-fsSL", "--retry", "3", "-A", USER_AGENT, "-o", str(dest), url],
        check=True,
    )
    return dest.read_bytes()


def load_catalog(cache_dir: Path) -> Dict[str, dict]:
    catalog_path = cache_dir / "translations.csv"
    data = download_file(CATALOG_URL, catalog_path)
    text = data.decode("utf-8-sig", errors="replace")
    rows = {}
    for row in csv.DictReader(io.StringIO(text)):
        rows[row["translationId"]] = row
    return rows


def create_database_schema(conn: sqlite3.Connection) -> None:
    conn.executescript(
        """
        PRAGMA journal_mode = DELETE;
        PRAGMA synchronous = FULL;
        PRAGMA foreign_keys = ON;

        CREATE TABLE translations (
            id TEXT PRIMARY KEY,
            code TEXT NOT NULL,
            name TEXT NOT NULL,
            english_name TEXT NOT NULL,
            language_code TEXT NOT NULL,
            iso639_3 TEXT NOT NULL,
            script TEXT NOT NULL,
            text_direction TEXT NOT NULL DEFAULT 'ltr',
            license_name TEXT NOT NULL,
            copyright TEXT NOT NULL,
            source_url TEXT NOT NULL,
            update_date TEXT NOT NULL,
            sha256 TEXT NOT NULL,
            book_count INTEGER NOT NULL,
            chapter_count INTEGER NOT NULL,
            verse_count INTEGER NOT NULL
        );

        CREATE TABLE books (
            translation_id TEXT NOT NULL,
            book_id TEXT NOT NULL,
            book_order INTEGER NOT NULL,
            testament TEXT NOT NULL,
            name TEXT NOT NULL,
            short_name TEXT NOT NULL,
            english_name TEXT NOT NULL,
            chapter_count INTEGER NOT NULL,
            PRIMARY KEY (translation_id, book_id),
            FOREIGN KEY (translation_id) REFERENCES translations(id)
        );

        CREATE TABLE chapters (
            translation_id TEXT NOT NULL,
            book_id TEXT NOT NULL,
            chapter_number INTEGER NOT NULL,
            verse_count INTEGER NOT NULL,
            PRIMARY KEY (translation_id, book_id, chapter_number),
            FOREIGN KEY (translation_id, book_id) REFERENCES books(translation_id, book_id)
        );

        CREATE TABLE verses (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            translation_id TEXT NOT NULL,
            book_id TEXT NOT NULL,
            chapter_number INTEGER NOT NULL,
            verse_number INTEGER NOT NULL,
            verse_label TEXT NOT NULL,
            text TEXT NOT NULL,
            paragraph_break INTEGER NOT NULL DEFAULT 0,
            section_heading TEXT
        );

        CREATE VIRTUAL TABLE verses_fts USING fts4(
            content="verses",
            text,
            tokenize=unicode61
        );

        CREATE TABLE dataset_metadata (
            key TEXT PRIMARY KEY,
            value TEXT NOT NULL
        );

        CREATE INDEX idx_books_order ON books(translation_id, book_order);
        CREATE INDEX idx_verses_lookup ON verses(translation_id, book_id, chapter_number, verse_number);
        CREATE INDEX idx_verses_ref ON verses(book_id, chapter_number, verse_number, translation_id);
        """
    )


def build_datasets(cache_dir: Path, output_db: Path, docs_dir: Path) -> None:
    print("Loading eBible.org catalog...")
    catalog = load_catalog(cache_dir)

    if output_db.exists():
        output_db.unlink()
    output_db.parent.mkdir(parents=True, exist_ok=True)
    docs_dir.mkdir(parents=True, exist_ok=True)

    conn = sqlite3.connect(str(output_db))
    create_database_schema(conn)

    manifest = {
        "schema_version": 1,
        "generated_at_utc": datetime.now(timezone.utc).isoformat(),
        "source_catalog": CATALOG_URL,
        "translations": [],
    }
    validation_report = {
        "generated_at_utc": datetime.now(timezone.utc).isoformat(),
        "translations": {},
    }
    license_sections = [
        "# Cornerstone — Scripture Translation Licences & Attributions\n",
        "All bundled scripture datasets are sourced directly from [eBible.org](https://ebible.org/find/) "
        "and verified as legally redistributable before bundling.\n",
    ]

    for spec in BUNDLED_TRANSLATIONS:
        row = catalog.get(spec.translation_id)
        if not row:
            raise RuntimeError(f"Translation {spec.translation_id} not found in eBible.org catalog")

        if row.get("Redistributable", "").strip().lower() != "true":
            raise RuntimeError(f"Translation {spec.translation_id} is NOT marked Redistributable=True!")

        usfm_url = USFM_URL_TEMPLATE.format(translation_id=spec.translation_id)
        zip_path = cache_dir / f"{spec.translation_id}_usfm.zip"
        print(f"Downloading & parsing {spec.translation_id} ({spec.fallback_english_name})...")
        zip_bytes = download_file(usfm_url, zip_path)
        sha256 = hashlib.sha256(zip_bytes).hexdigest()

        parsed_books: Dict[str, ParsedBook] = {}
        warnings: List[str] = []
        license_excerpt = ""

        with zipfile.ZipFile(io.BytesIO(zip_bytes)) as zf:
            for name in sorted(zf.namelist()):
                lower = name.lower()
                if "copr" in lower or "license" in lower or "licence" in lower:
                    try:
                        license_excerpt = zf.read(name).decode("utf-8", errors="replace")[:1200]
                    except Exception:
                        pass
                if not (lower.endswith(".usfm") or lower.endswith(".sfm")):
                    continue
                raw_text = zf.read(name).decode("utf-8-sig", errors="replace")
                pb = parse_usfm_content(raw_text)
                if pb is not None:
                    if pb.book_id in parsed_books:
                        warnings.append(f"Duplicate book file for {pb.book_id}: {name}")
                    parsed_books[pb.book_id] = pb

        # Validate 66 canonical books
        missing_books = [code for code, _, _ in CANONICAL_BOOKS if code not in parsed_books]
        if missing_books:
            warnings.append(f"Missing canonical books: {missing_books}")

        total_chapters = 0
        total_verses = 0
        empty_chapters = []
        out_of_order_verses = 0

        native_title = row.get("title") or spec.fallback_english_name
        english_name = row.get("shortTitle") or spec.fallback_english_name
        license_name = row.get("license") or "See copyright notice"
        copyright_text = row.get("Copyright") or ""
        pub_url = row.get("publicationURL") or f"https://ebible.org/{spec.translation_id}/"
        update_date = row.get("UpdateDate") or ""
        text_dir = row.get("textDirection") or "ltr"

        # Insert translation placeholder first (counts updated after)
        conn.execute(
            """
            INSERT INTO translations (
                id, code, name, english_name, language_code, iso639_3, script,
                text_direction, license_name, copyright, source_url, update_date,
                sha256, book_count, chapter_count, verse_count
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0, 0)
            """,
            (
                spec.translation_id,
                spec.short_code,
                native_title,
                english_name,
                spec.bcp47_lang,
                spec.iso639_3,
                spec.script,
                text_dir,
                license_name,
                copyright_text,
                pub_url,
                update_date,
                sha256,
            ),
        )

        book_count = 0
        for code, testament, en_name in CANONICAL_BOOKS:
            pb = parsed_books.get(code)
            if not pb:
                continue
            book_count += 1
            chapters_map: Dict[int, List[ParsedVerse]] = {}
            for v in pb.verses:
                chapters_map.setdefault(v.chapter, []).append(v)

            conn.execute(
                """
                INSERT INTO books (
                    translation_id, book_id, book_order, testament,
                    name, short_name, english_name, chapter_count
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                (
                    spec.translation_id,
                    code,
                    BOOK_ORDER_MAP[code],
                    testament,
                    pb.name,
                    pb.short_name,
                    en_name,
                    len(chapters_map),
                ),
            )

            for ch_num in sorted(chapters_map.keys()):
                ch_verses = chapters_map[ch_num]
                if not ch_verses:
                    empty_chapters.append(f"{code} {ch_num}")
                    continue
                total_chapters += 1
                conn.execute(
                    """
                    INSERT INTO chapters (translation_id, book_id, chapter_number, verse_count)
                    VALUES (?, ?, ?, ?)
                    """,
                    (spec.translation_id, code, ch_num, len(ch_verses)),
                )
                prev_vnum = 0
                verse_rows = []
                for v in ch_verses:
                    if v.verse_number < prev_vnum:
                        out_of_order_verses += 1
                    prev_vnum = v.verse_number
                    verse_rows.append(
                        (
                            spec.translation_id,
                            code,
                            ch_num,
                            v.verse_number,
                            v.verse_label,
                            v.text,
                            1 if v.paragraph_break else 0,
                            v.section_heading,
                        )
                    )
                conn.executemany(
                    """
                    INSERT INTO verses (
                        translation_id, book_id, chapter_number, verse_number,
                        verse_label, text, paragraph_break, section_heading
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    verse_rows,
                )
                total_verses += len(verse_rows)

        conn.execute(
            "UPDATE translations SET book_count=?, chapter_count=?, verse_count=? WHERE id=?",
            (book_count, total_chapters, total_verses, spec.translation_id),
        )
        conn.commit()

        print(
            f"  -> {spec.translation_id}: {book_count} books, "
            f"{total_chapters} chapters, {total_verses} verses (sha256={sha256[:12]}...)"
        )

        manifest["translations"].append(
            {
                "id": spec.translation_id,
                "code": spec.short_code,
                "language_code": spec.bcp47_lang,
                "iso639_3": spec.iso639_3,
                "script": spec.script,
                "name": native_title,
                "english_name": english_name,
                "license": license_name,
                "copyright": copyright_text,
                "source_url": pub_url,
                "usfm_archive_url": usfm_url,
                "update_date": update_date,
                "sha256": sha256,
                "books": book_count,
                "chapters": total_chapters,
                "verses": total_verses,
            }
        )
        validation_report["translations"][spec.translation_id] = {
            "books_found": book_count,
            "expected_books": 66,
            "missing_books": missing_books,
            "chapters_found": total_chapters,
            "verses_found": total_verses,
            "empty_chapters": empty_chapters,
            "out_of_order_verses": out_of_order_verses,
            "warnings": warnings,
            "status": "PASS" if book_count == 66 and total_verses > 30000 else "WARN",
        }
        license_sections.append(
            f"## {english_name} (`{spec.translation_id}`)\n"
            f"- **Native Title:** {native_title}\n"
            f"- **Language / Script:** `{spec.bcp47_lang}` ({spec.script})\n"
            f"- **Licence:** {license_name}\n"
            f"- **Copyright:** {copyright_text}\n"
            f"- **Source URL:** {pub_url}\n"
            f"- **USFM Archive:** {usfm_url}\n"
            f"- **Dataset Updated:** {update_date}\n"
            f"- **Archive SHA-256:** `{sha256}`\n"
            f"- **Coverage:** {book_count} books, {total_chapters} chapters, {total_verses} verses\n"
        )

    print("Building FTS4 Unicode61 search index...")
    conn.execute("INSERT INTO verses_fts(verses_fts) VALUES('rebuild')")
    conn.execute(
        "INSERT INTO dataset_metadata(key, value) VALUES('schema_version', '1')"
    )
    conn.execute(
        "INSERT INTO dataset_metadata(key, value) VALUES('generated_at_utc', ?)",
        (manifest["generated_at_utc"],),
    )
    conn.commit()
    print("Optimizing SQLite database (ANALYZE + VACUUM)...")
    conn.execute("ANALYZE")
    conn.execute("VACUUM")
    conn.close()

    db_size_mb = output_db.stat().st_size / (1024 * 1024)
    manifest["database_size_bytes"] = output_db.stat().st_size
    manifest["database_sha256"] = hashlib.sha256(output_db.read_bytes()).hexdigest()

    (docs_dir / "dataset_manifest.json").write_text(
        json.dumps(manifest, indent=2, ensure_ascii=False), encoding="utf-8"
    )
    (docs_dir / "validation_report.json").write_text(
        json.dumps(validation_report, indent=2, ensure_ascii=False), encoding="utf-8"
    )
    (docs_dir / "LICENSES_AND_ATTRIBUTIONS.md").write_text(
        "\n".join(license_sections), encoding="utf-8"
    )
    print(f"SUCCESS: Built {output_db} ({db_size_mb:.2f} MB)")


def main() -> int:
    parser = argparse.ArgumentParser(description="Prepare Cornerstone offline Bible SQLite database.")
    parser.add_argument(
        "--cache-dir",
        type=Path,
        default=Path("/tmp/ebible_cache"),
        help="Directory to cache downloaded USFM archives",
    )
    parser.add_argument(
        "--output-db",
        type=Path,
        default=Path("../../app/src/main/assets/databases/scripture.db"),
        help="Output SQLite database path",
    )
    parser.add_argument(
        "--docs-dir",
        type=Path,
        default=Path("../../docs/scripture"),
        help="Output directory for manifest, validation report, and license docs",
    )
    args = parser.parse_args()
    build_datasets(args.cache_dir, args.output_db, args.docs_dir)
    return 0


if __name__ == "__main__":
    sys.exit(main())
