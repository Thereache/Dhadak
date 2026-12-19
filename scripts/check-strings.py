#!/usr/bin/env python3
"""Translation gate for Ruta.

English is the source language in values/strings.xml. Ruta ships English
only today. If a values-<code>/strings.xml translation is added later, this
script fails when it disagrees with English on keys, empty values or format
placeholders, so Weblate or a hand edit can never ship a crash from a broken
format string.

Run: python3 scripts/check-strings.py
"""

from __future__ import annotations

import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res"
BASE = RES / "values/strings.xml"
LOCALES = ROOT / "app/src/main/res/xml/locales_config.xml"
MANIFEST = ROOT / "app/src/main/AndroidManifest.xml"

PLACEHOLDER = re.compile(r"%(?:\d+\$)?[a-zA-Z]")
TOOLS_LOCALE = "{http://schemas.android.com/tools}locale"


def fail(message: str) -> None:
    print("FAIL:", message)
    raise SystemExit(1)


def load(path: Path) -> tuple[ET.Element, dict[str, str]]:
    if not path.is_file():
        fail(f"missing {path.relative_to(ROOT)}")
    root = ET.parse(path).getroot()
    values: dict[str, str] = {}
    for node in root:
        name = node.get("name")
        if name is None:
            fail(f"{path.relative_to(ROOT)}: element without a name")
        if node.get("translatable") == "false":
            continue
        if node.tag == "string":
            values[name] = "".join(node.itertext())
        elif node.tag == "string-array":
            values[name] = "\u0000".join(
                "".join(item.itertext()) for item in node.findall("item")
            )
        elif node.tag == "plurals":
            values[name] = "\u0000".join(
                "".join(item.itertext()) for item in node.findall("item")
            )
        else:
            continue
        if not values[name].strip():
            fail(f"{path.relative_to(ROOT)}: empty value for {name}")
    return root, values


def placeholders(text: str) -> set[str]:
    return set(PLACEHOLDER.findall(text.replace("%%", "")))


def main() -> None:
    base_root, base = load(BASE)

    if base_root.get(TOOLS_LOCALE) != "en":
        fail("values/strings.xml must declare tools:locale=\"en\"")

    # Any translation that exists must match English exactly.
    translations = sorted(
        path
        for path in RES.glob("values-*/strings.xml")
        if path.parent.name != "values-night"
    )
    codes = []
    for path in translations:
        code = path.parent.name.removeprefix("values-")
        codes.append(code)
        _, translated = load(path)
        missing = sorted(base.keys() - translated.keys())
        if missing:
            fail(f"{code} is missing keys: " + ", ".join(missing))
        extra = sorted(translated.keys() - base.keys())
        if extra:
            fail(f"{code} has keys that English does not: " + ", ".join(extra))
        for key in sorted(base):
            base_placeholders = placeholders(base[key])
            other_placeholders = placeholders(translated[key])
            if base_placeholders != other_placeholders:
                fail(
                    f"{key}: placeholders differ, English {sorted(base_placeholders)} "
                    f"vs {code} {sorted(other_placeholders)}"
                )

    if not LOCALES.is_file():
        fail("missing app/src/main/res/xml/locales_config.xml")
    locale_root = ET.parse(LOCALES).getroot()
    locales = {
        node.get("{http://schemas.android.com/apk/res/android}name")
        for node in locale_root.findall("locale")
    }
    for code in ["en", *codes]:
        if code not in locales:
            fail(f"locales_config.xml is missing {code}")

    manifest = MANIFEST.read_text(encoding="utf-8")
    if 'android:localeConfig="@xml/locales_config"' not in manifest:
        fail("AndroidManifest.xml does not reference @xml/locales_config")

    shipped = ", ".join(["English base", *codes]) if codes else "English only"
    print(f"OK: {len(base)} translatable strings, {shipped}")


if __name__ == "__main__":
    main()
