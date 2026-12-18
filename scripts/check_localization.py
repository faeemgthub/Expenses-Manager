#!/usr/bin/env python3
"""
CI & local localization gate for Expense Manager (English + Hindi).

Verifies:
1. Key parity between app/src/main/res/values/strings.xml and values-hi/strings.xml.
2. Non-empty Hindi translations containing Devanagari script when translating prose.
3. Printf format specifier parity (%s, %d, %1$s, etc.) between English and Hindi.
4. All R.string.<key> usages in Kotlin and @string/<key> usages in XML resolve in both locales.
"""

from __future__ import annotations

import pathlib
import re
import sys
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parent.parent
EN_XML = ROOT / "app/src/main/res/values/strings.xml"
HI_XML = ROOT / "app/src/main/res/values-hi/strings.xml"
JAVA_DIR = ROOT / "app/src/main/java"
RES_DIR = ROOT / "app/src/main/res"
MANIFEST_XML = ROOT / "app/src/main/AndroidManifest.xml"

DEVANAGARI_RE = re.compile(r"[\u0900-\u097F]")
FORMAT_SPEC_RE = re.compile(r"%(?:\d+\$)?[sdfoxegc]")
R_STRING_RE = re.compile(r"\bR\.string\.([a-zA-Z0-9_]+)")
AT_STRING_RE = re.compile(r"@string/([a-zA-Z0-9_]+)")

# Tokens allowed to remain identical if standalone (none currently standalone, kept for extensibility)
ALLOW_IDENTICAL_KEYS: set[str] = set()


def parse_strings(path: pathlib.Path) -> dict[str, str]:
    if not path.exists():
        raise FileNotFoundError(f"Missing strings file: {path}")
    tree = ET.parse(path)
    root = tree.getroot()
    out: dict[str, str] = {}
    for elem in root.findall("string"):
        name = elem.attrib.get("name", "").strip()
        if not name:
            continue
        text = "".join(elem.itertext()).strip()
        if name in out:
            raise ValueError(f"Duplicate <string name='{name}'> in {path}")
        out[name] = text
    return out


def extract_format_specs(value: str) -> list[str]:
    return sorted(FORMAT_SPEC_RE.findall(value))


def main() -> int:
    errors: list[str] = []
    try:
        en_map = parse_strings(EN_XML)
        hi_map = parse_strings(HI_XML)
    except Exception as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 1

    missing_in_hi = sorted(set(en_map) - set(hi_map))
    extra_in_hi = sorted(set(hi_map) - set(en_map))

    if missing_in_hi:
        errors.append(f"Missing in values-hi/strings.xml ({len(missing_in_hi)}): {', '.join(missing_in_hi)}")
    if extra_in_hi:
        errors.append(f"Extra keys in values-hi/strings.xml ({len(extra_in_hi)}): {', '.join(extra_in_hi)}")

    for key, en_val in sorted(en_map.items()):
        if not en_val:
            errors.append(f"Empty English string for key '{key}'")
            continue
        hi_val = hi_map.get(key)
        if hi_val is None:
            continue
        if not hi_val:
            errors.append(f"Empty Hindi string for key '{key}'")
            continue
        if key not in ALLOW_IDENTICAL_KEYS:
            if not DEVANAGARI_RE.search(hi_val):
                errors.append(f"Hindi string '{key}' does not contain Devanagari translation: {hi_val!r}")
            if hi_val == en_val:
                errors.append(f"Hindi string '{key}' is identical to English: {hi_val!r}")
        en_specs = extract_format_specs(en_val)
        hi_specs = extract_format_specs(hi_val)
        if en_specs != hi_specs:
            errors.append(
                f"Format specifier mismatch for '{key}': en={en_specs} vs hi={hi_specs}"
            )

    referenced_keys: set[str] = set()
    for kt_file in JAVA_DIR.rglob("*.kt"):
        content = kt_file.read_text(encoding="utf-8")
        referenced_keys.update(R_STRING_RE.findall(content))

    for xml_file in list(RES_DIR.rglob("*.xml")) + ([MANIFEST_XML] if MANIFEST_XML.exists() else []):
        content = xml_file.read_text(encoding="utf-8")
        referenced_keys.update(AT_STRING_RE.findall(content))

    missing_refs_en = sorted(referenced_keys - set(en_map))
    missing_refs_hi = sorted(referenced_keys - set(hi_map))
    if missing_refs_en:
        errors.append(f"Unresolved string references in values/strings.xml: {', '.join(missing_refs_en)}")
    if missing_refs_hi:
        errors.append(f"Unresolved string references in values-hi/strings.xml: {', '.join(missing_refs_hi)}")

    if errors:
        print("Localization check FAILED:", file=sys.stderr)
        for err in errors:
            print(f"  - {err}", file=sys.stderr)
        return 1

    print(
        f"Localization check PASSED: {len(en_map)} en/hi string resources verified, "
        f"{len(referenced_keys)} code/manifest references resolved, 0 missing or untranslated."
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
