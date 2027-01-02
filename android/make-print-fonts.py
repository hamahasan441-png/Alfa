"""Makes the two fonts that PDF files are written with, from the font of the app. Needs fontTools 4.

    python3 make-print-fonts.py

PDF keeps a font best when it has one fixed weight, so the weights 400 and 700 are taken out of the
variable font. Many joined forms, above all those of ڕ ڵ ێ ە, have no character of their own, and a PDF
could not say which letter was written. They get characters of the private area here, and letters.txt
says what each stands for; pdf.py puts the letters themselves in. The drawn shapes are not changed.
"""
from pathlib import Path
import unicodedata

from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

HERE = Path(__file__).resolve().parent / 'app/src/main'


def spoken(font):
    """What each glyph without a character was made from, found by going back through the substitutions."""
    chars = {}
    for c, g in sorted(font.getBestCmap().items()):
        chars.setdefault(g, unicodedata.normalize('NFKC', chr(c)) if 0xFB50 <= c <= 0xFEFF else chr(c))
    bare = set()
    while True:
        more = {}
        for lookup in font['GSUB'].table.LookupList.Lookup:
            for s in lookup.SubTable:
                s = getattr(s, 'ExtSubTable', s)
                for a, b in getattr(s, 'mapping', {}).items():
                    if isinstance(b, str) and a in chars and b not in chars:
                        more.setdefault(b, chars[a])
                for a, sets in getattr(s, 'ligatures', {}).items():
                    for x in sets:
                        if x.LigGlyph not in chars and all(g in chars for g in (a, *x.Component)):
                            more.setdefault(x.LigGlyph, ''.join(chars[g] for g in (a, *x.Component)))
        if not more:
            return {g: chars[g] for g in font.getGlyphOrder() if g in bare}
        chars.update(more)
        bare |= set(more)


for name, weight in (('regular', 400), ('bold', 700)):
    font = TTFont(HERE / 'res/font/vazirmatn.ttf', recalcTimestamp=False)
    font = instancer.instantiateVariableFont(font, {'wght': weight}, inplace=True, updateFontNames=False)
    forms = spoken(font)
    for table in font['cmap'].tables:
        if table.isUnicode():
            # Two apart, so that no PDF writes them as one range.
            for i, glyph in enumerate(forms):
                table.cmap[0xE000 + 2 * i] = glyph
    (HERE / 'assets/run/letters.txt').write_text('\n'.join(forms.values()), encoding='utf-8')
    for tag in ('DSIG', 'STAT', 'MVAR', 'HVAR', 'avar'):
        if tag in font:
            del font[tag]
    out = HERE / f'res/font/print_{name}.ttf'
    font.save(out)
    print(out.name, out.stat().st_size)
