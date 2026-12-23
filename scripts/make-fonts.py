#!/usr/bin/env python3
"""Makes phone/src/main/res/font from the variable fonts of https://github.com/google/fonts (needs fonttools).

usage: make-fonts.py <folder with ofl/<family>/f.ttf> <output folder>

The SIL Open Font License allows changed copies. Lora and Dancing Script reserve their names, so no copy keeps one.
Kept: Latin letters with all Vietnamese marks, digits, punctuation. Android takes other scripts from the system.
"""
import sys
from pathlib import Path
from fontTools import subset
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont

FAMILIES = {"lora": "serif", "nunito": "round", "dancingscript": "script"}
# Basic Latin to Latin Extended-B, spacing marks, combining marks, Vietnamese, punctuation, currency signs.
LETTERS = [*range(0x20, 0x250), *range(0x2B0, 0x370), *range(0x1E00, 0x1F00), *range(0x2010, 0x2028), 0x2030, 0x2039, 0x203A, *range(0x20A0, 0x20C0), 0x2116, 0x2122]
source, target = Path(sys.argv[1]), Path(sys.argv[2])
for family, name in FAMILIES.items():
    font = TTFont(source / family / "f.ttf")
    options = subset.Options(layout_features=["kern", "mark", "mkmk", "ccmp", "locl", "liga", "calt"], name_IDs=[0, 1, 2, 3, 4, 5, 6, 13, 14], notdef_outline=True, hinting=False)
    cutter = subset.Subsetter(options)
    cutter.populate(unicodes=LETTERS)
    cutter.subset(font)
    instantiateVariableFont(font, {"wght": (400, 700)}, inplace=True)
    title = "Wear Bridge " + name.capitalize()
    for record in list(font["name"].names):
        if record.nameID in (1, 3, 4, 6, 16):
            record.string = title.replace(" ", "") if record.nameID == 6 else title
    # At the same size Dancing Script draws smaller than the others.
    font["head"].unitsPerEm = round(font["head"].unitsPerEm / {"script": 1.08}.get(name, 1))
    # The same line height for all, so that a font does not move or shrink the lines.
    size = font["head"].unitsPerEm
    ascent, descent = round(size * .97), round(size * .25)
    font["hhea"].ascent, font["hhea"].descent, font["hhea"].lineGap = ascent, -descent, 0
    font["OS/2"].sTypoAscender, font["OS/2"].sTypoDescender, font["OS/2"].sTypoLineGap = ascent, -descent, 0
    font["OS/2"].usWinAscent, font["OS/2"].usWinDescent = ascent, descent
    font.save(target / f"cap_{name}.ttf")
    glyphs, cmap = font["glyf"], font.getBestCmap()
    text = "Nguyễn Thị Ướng Quỳnh Ỷ Ỗ Ặ đĐ"
    missing = [c for c in text if ord(c) not in cmap] + [hex(c) for c in range(0x1EA0, 0x1EFA) if c not in cmap]
    tall = max((glyphs[cmap[ord(c)]].yMax / size, c) for c in "ỖẶỶƯỲẤ")
    low = min((glyphs[cmap[ord(c)]].yMin / size, c) for c in "ịọỵ")
    print(name, (target / f"cap_{name}.ttf").stat().st_size, "missing", missing, "top %.2f %s" % tall, "bottom %.2f %s" % low, "x/H %.2f" % (glyphs[cmap[ord("H")]].yMax / size))
