#!/usr/bin/env python3
"""Wakan: show "Wakan" instead of "Metrolist" in the app's user-facing text.

Rewrites the word "Metrolist" inside <string> and <item> values of
shared/src/commonMain/composeResources/values*/strings.xml, in every language.
Comments, "MetrolistGroup", links and the credit lines are left alone.

Run it again after each merge from upstream (Metrolist): if a merge conflicts in
these catalogs, take upstream's version, then run this script.

    python3 scripts/wakan_rebrand.py          # apply
    python3 scripts/wakan_rebrand.py --check  # exit 1 if something is left to rebrand
"""

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent / "shared/src/commonMain/composeResources"
# Lines that credit the original project keep its name, and so do lines about Metrolist itself:
# its old version 13, its team, its support page and its repository (the Discord button opens it).
KEEP_KEYS = {
    "credits_creator",
    "credits_license_desc",
    "classic_recommendations_desc",
    "classic_recommendations_desc_desktop",
    "equalizer_usage_warning",
    "support_prompt_message",
    "discord_button2_text_default",
}
ELEMENT = re.compile(r'(<(string|item)\b([^>]*)>)(.*?)(</\2>)', re.S)
NAME = re.compile(r'\bname="([^"]+)"')
# The word may follow an escaped line break in the XML ("…\nMetrolist will restart"):
# \b sees the "n" of "\n" as a letter, so look behind for letters by hand.
WORD = re.compile(r'(?:(?<=\\[nt])|(?<![A-Za-z0-9_]))Metrolist\b(?![./@-]\w)')
# Product names built on the word, shown as the app's name (e.g. the account menu's "Metrolist-KMP (version)").
PRODUCT = re.compile(r'\bMetrolist-KMP\b')


def rebrand(text: str) -> tuple[str, int]:
    count = 0
    current_plural = None

    def element(match: re.Match) -> str:
        nonlocal count
        open_tag, tag, attrs, body, close_tag = match.groups()
        name = NAME.search(attrs)
        key = name.group(1) if name else current_plural
        if key in KEEP_KEYS or (key or "").startswith("wakan_"):
            return match.group(0)
        new_body, n = WORD.subn("Wakan", body)
        new_body, m = PRODUCT.subn("Wakan", new_body)
        count += n + m
        return open_tag + new_body + close_tag

    return ELEMENT.sub(element, text), count


def main() -> int:
    check = "--check" in sys.argv
    total = 0
    for path in sorted(ROOT.glob("values*/strings.xml")):
        original = path.read_text(encoding="utf-8")
        updated, count = rebrand(original)
        if count:
            total += count
            if not check:
                path.write_text(updated, encoding="utf-8")
    action = "to rebrand" if check else "rebranded"
    print(f"{total} occurrence(s) {action}")
    return 1 if check and total else 0


if __name__ == "__main__":
    sys.exit(main())
