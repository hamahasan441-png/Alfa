"""Reads, changes and makes the PDF and Word files of a project, in the same closed place where programs run.

The app runs this file with pdf.py or word.py after it.

job.json says what to do. said.json holds the answer, and out.pdf or out.docx the new file.
Everything that is drawn on a PDF comes ready from the app in over.pdf, so that Kurdish is joined
as it is everywhere on the phone. A Refuse is told to the model as it stands.
"""
import copy, io, json, re, sys, unicodedata

job = json.load(open('job.json', encoding='utf-8'))


class Refuse(Exception):
    pass


RTL = re.compile('[\u0590-\u08ff\ufb1d-\ufdfd\ufe70-\ufefc]')
LTR = re.compile('[A-Za-z\u00c0-\u02af\u0370-\u052f]')


def side(text):
    """The direction of a text is that of its first letter. None: it has no letters, only numbers and signs."""
    return next((bool(RTL.match(c)) for c in text if not c.isdigit() and (RTL.match(c) or LTR.match(c))), None)


def rtl(text):
    return bool(side(text))


def places(say, last, what='page'):
    """'1,3,5-7' as numbers that exist. 'all' is every one; a falling range turns the order round."""
    say = str(say if say is not None else 'all').strip().lower()
    if say in ('all', ''):
        return list(range(last))
    out = []
    for part in say.replace('–', '-').split(','):
        m = re.fullmatch(r'\s*(\d+|last)\s*(?:-\s*(\d+|last)?)?\s*', part)
        if not m:
            raise Refuse(f'"{say}" does not name {what}s. Write them like 1,3,5-7.')
        a = last if m[1] == 'last' else int(m[1])
        b = (last if m[2] in (None, 'last') else int(m[2])) if '-' in part else a
        for n in (a, b):
            if not 1 <= n <= last:
                raise Refuse(f'There is no {what} {n}: there are {last}.')
        out += range(a - 1, b) if a <= b else range(a - 1, b - 2, -1)
    if not out:
        raise Refuse(f'No {what} was named.')
    return out


def answer(**can):
    """Does what was asked and leaves word of it."""
    try:
        said = can[job['do']]()
    except Refuse as e:
        said = {'refuse': str(e)}
    with open('said.json', 'w', encoding='utf-8') as f:
        json.dump(said, f, ensure_ascii=False)
