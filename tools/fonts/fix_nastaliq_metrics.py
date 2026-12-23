"""Fix the vertical metrics of the bundled Noto Nastaliq Urdu fonts.

Why: Android reserves exactly the font's ascent above the first line of a TextView and its
descent below the last line (includeFontPadding is off for Urdu). Upstream Noto Nastaliq Urdu
declares ascent 1.904em / descent 0.596em, but real Urdu words draw higher and lower than that,
so their ink gets cut off at the view edge:

    word        regular top   bold top   (em above the baseline)
    کیمیکل        2.28          2.40
    کیجیے         2.17          2.38
    مکھی / لکھی   2.03          2.30
    بیکٹیریا     -0.70         -0.72      (em below the baseline)

This script raises hhea, OS/2 typo and OS/2 win ascent/descent to cover those words with a small
margin (about 0.02-0.04em; every bit of extra ascent makes each Urdu line taller).
Glyphs, shaping and advances are untouched. The OFL 1.1 allows modified versions, and the font
declares no Reserved Font Name.

Usage (from the repo root; needs `pip install fonttools uharfbuzz`):
    python tools/fonts/fix_nastaliq_metrics.py          # patch the fonts in place (idempotent)
    python tools/fonts/fix_nastaliq_metrics.py --check  # measure app text against the metrics
"""

import argparse
import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

from fontTools.ttLib import TTFont

ROOT = Path(__file__).resolve().parents[2]
FONT_DIR = ROOT / "app/src/main/res/font"
# Target metrics in font units (unitsPerEm = 1000).
TARGETS = {
    "noto_nastaliq_urdu_regular.ttf": {"ascent": 2300, "descent": 720},
    "noto_nastaliq_urdu_bold.ttf": {"ascent": 2440, "descent": 750},
}
# Real words that must always fit, plus every Urdu string the app ships.
EXTRA_WORDS = ["کیمیکل", "کیجیے", "لیجیے", "گچھا", "کھجور", "لکّھی", "مکھی", "لکھی", "بیکٹیریا", "حجم"]


def patch(path: Path, ascent: int, descent: int) -> None:
    font = TTFont(path)
    assert font["head"].unitsPerEm == 1000, "targets assume unitsPerEm = 1000"
    hhea, os2 = font["hhea"], font["OS/2"]
    hhea.ascent, hhea.descent, hhea.lineGap = ascent, -descent, 0
    os2.sTypoAscender, os2.sTypoDescender, os2.sTypoLineGap = ascent, -descent, 0
    os2.usWinAscent = max(ascent, font["head"].yMax)
    os2.usWinDescent = max(descent, -font["head"].yMin)
    font.save(path)
    print(f"{path.name}: ascent {ascent / 1000:.3f}em, descent {descent / 1000:.3f}em")


def app_words() -> set[str]:
    texts = []
    for el in ET.parse(ROOT / "app/src/main/res/values-ur/strings.xml").getroot().iter():
        if el.text:
            texts.append(el.text)

    def walk(node):
        if isinstance(node, str):
            texts.append(node)
        elif isinstance(node, dict):
            for v in node.values():
                walk(v)
        elif isinstance(node, list):
            for v in node:
                walk(v)

    walk(json.loads((ROOT / "app/src/main/assets/diseases_ur.json").read_text(encoding="utf-8")))
    words = {w for t in texts for w in re.split(r"\s+", t.replace("\\n", " ")) if w}
    return words | set(EXTRA_WORDS)


def check() -> int:
    import uharfbuzz as hb

    words = app_words()
    failed = 0
    for name in TARGETS:
        path = FONT_DIR / name
        font = TTFont(path)
        ascent, descent = font["hhea"].ascent, -font["hhea"].descent
        hb_font = hb.Font(hb.Face(hb.Blob.from_file_path(str(path))))
        top, bottom = (-1e9, ""), (1e9, "")
        for word in words:
            buf = hb.Buffer()
            buf.add_str(word)
            buf.guess_segment_properties()
            hb.shape(hb_font, buf)
            for info, pos in zip(buf.glyph_infos, buf.glyph_positions):
                ext = hb_font.get_glyph_extents(info.codepoint)
                if ext and ext.height:
                    top = max(top, (pos.y_offset + ext.y_bearing, word))
                    bottom = min(bottom, (pos.y_offset + ext.y_bearing + ext.height, word))
        ok = top[0] <= ascent and -bottom[0] <= descent
        failed += not ok
        print(f"{name}: ink {top[0] / 1000:.2f}em ({top[1]}) / {bottom[0] / 1000:.2f}em ({bottom[1]}), "
              f"metrics {ascent / 1000:.2f}em / -{descent / 1000:.2f}em -> {'OK' if ok else 'TOO SMALL'}")
    return 1 if failed else 0


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--check", action="store_true", help="measure app text against the current metrics")
    if parser.parse_args().check:
        sys.exit(check())
    for file_name, target in TARGETS.items():
        patch(FONT_DIR / file_name, **target)
