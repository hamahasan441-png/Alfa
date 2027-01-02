# The Word half of paper.py, which stands before it when it runs.

W = '{http://schemas.openxmlformats.org/wordprocessingml/2006/main}'
R = '{http://schemas.openxmlformats.org/officeDocument/2006/relationships}'
A = '{http://schemas.openxmlformats.org/drawingml/2006/main}'


def q(tag):
    return W + tag


def word(path):
    import docx
    try:
        return docx.Document(path)
    except Exception as e:
        raise Refuse(f'This is not a Word file that can be read ({type(e).__name__}). Old .doc files and files with a password cannot be opened.')


def body(d):
    """What stands in the document one after another: paragraphs and tables, also those inside content controls."""
    out = []

    def go(el):
        for x in el:
            if x.tag in (q('p'), q('tbl')):
                out.append(x)
            elif x.tag == q('sdt') and x.find(q('sdtContent')) is not None:
                go(x.find(q('sdtContent')))
    go(d.element.body)
    return out


def own(p, tag):
    """Parts of a paragraph that count: nothing deleted, nothing of a text box inside it, nothing of an older Word's copy."""
    for x in p.iter(tag):
        up = x.getparent()
        while up is not None and up is not p:
            if up.tag in (q('del'), q('moveFrom'), q('txbxContent')) or up.tag.endswith('}Fallback'):
                break
            up = up.getparent()
        if up is p:
            yield x


def said(r):
    out = ''
    for x in r:
        if x.tag == q('t'):
            out += x.text or ''
        elif x.tag == q('tab'):
            out += '\t'
        elif x.tag in (q('br'), q('cr')) and x.get(q('type')) is None:
            out += '\n'
        elif x.tag == q('noBreakHyphen'):
            out += '-'
    return out


def on(pr, tag):
    x = pr.find(q(tag)) if pr is not None else None
    return x is not None and x.get(q('val')) not in ('0', 'false', 'none')


class Look:
    """What a document calls its styles and lists."""

    def __init__(self, d):
        self.d, self.styles, self.lists = d, {}, {}
        for s in d.styles.element.iter(q('style')):
            n = s.find(q('name'))
            based = s.find(q('basedOn'))
            pr = s.find(q('pPr'))
            self.styles[s.get(q('styleId'))] = ((n.get(q('val')) if n is not None else '').lower(), based.get(q('val')) if based is not None else None, pr)
        try:
            num = d.part.numbering_part.element
        except Exception:
            return
        kinds = {a.get(q('abstractNumId')): {l.get(q('ilvl')): (l.find(q('numFmt')).get(q('val')) if l.find(q('numFmt')) is not None else 'decimal') for l in a.iter(q('lvl'))} for a in num.iter(q('abstractNum'))}
        for n in num.iter(q('num')):
            a = n.find(q('abstractNumId'))
            self.lists[n.get(q('numId'))] = kinds.get(a.get(q('val')) if a is not None else None, {})

    def chain(self, p):
        pr = p.find(q('pPr'))
        s = pr.find(q('pStyle')) if pr is not None else None
        at, seen = s.get(q('val')) if s is not None else None, 0
        while at in self.styles and seen < 12:
            yield self.styles[at]
            at, seen = self.styles[at][1], seen + 1

    def level(self, p):
        for name, _, pr in self.chain(p):
            if name == 'title':
                return 1
            m = re.fullmatch(r'heading (\d)', name)
            if m:
                return min(6, int(m[1]))
        return 0

    def item(self, p):
        """(depth, a number?) of a list item."""
        for pr in [p.find(q('pPr'))] + [x[2] for x in self.chain(p)]:
            n = pr.find(q('numPr')) if pr is not None else None
            if n is None:
                continue
            i, l = n.find(q('numId')), n.find(q('ilvl'))
            at = l.get(q('val')) if l is not None else '0'
            if i is None or i.get(q('val')) == '0':
                return None
            return int(at), self.lists.get(i.get(q('val')), {}).get(at, 'decimal') != 'bullet'
        return None


def plain(p):
    return ''.join(said(r) for r in own(p, q('r')))


def marked(d, p, pictures):
    """A paragraph with the signs of Markdown for what is bold, slanted, crossed out or a link."""
    parts = []
    for r in own(p, q('r')):
        text, pr = said(r), r.find(q('rPr'))
        up = r.getparent()
        link = ''
        if up.tag == q('hyperlink') and up.get(R + 'id') in d.part.rels:
            link = d.part.rels[up.get(R + 'id')]._target if d.part.rels[up.get(R + 'id')].is_external else ''
        look = (on(pr, 'b') or on(pr, 'bCs') and rtl(text), on(pr, 'i') or on(pr, 'iCs') and rtl(text), on(pr, 'strike'), link)
        if text:
            if parts and parts[-1][0] == look:
                parts[-1][1] += text
            else:
                parts.append([look, text])
        for b in r.iter(A + 'blip'):
            at = b.get(R + 'embed')
            if at in d.part.rels and not d.part.rels[at].is_external:
                name = pictures(d.part.rels[at].target_part)
                parts.append([None, f'![picture]({name})'])
    out = ''
    for look, text in parts:
        core = text.strip()
        if look and core:
            sign = ('**' if look[0] else '') + ('*' if look[1] else '') + ('~~' if look[2] else '')
            new = sign + core + sign[::-1]
            if look[3]:
                new = f'[{new}]({look[3]})'
            text = text.replace(core, new, 1)
        out += text
    return out


def cells(row):
    """The cells of a row, a wide one as often as it is wide, so that columns keep their numbers."""
    for c in row.iter(q('tc')):
        up = c.getparent()
        while up.tag not in (q('tr'),):
            up = up.getparent()
        if up is not row:
            continue
        span = c.find(f'{q("tcPr")}/{q("gridSpan")}')
        yield c, int(span.get(q('val'))) if span is not None else 1


class Pictures:
    """The pictures inside a document, each once, by a name of their own."""

    def __init__(self):
        self.names, self.parts = {}, []

    def __call__(self, part):
        if part.partname not in self.names:
            self.names[part.partname] = f'picture-{len(self.parts) + 1}.{part.partname.ext}'
            self.parts.append(part)
        return self.names[part.partname]


def blocks(d, pictures):
    look = Look(d)
    for n, el in enumerate(body(d), 1):
        if el.tag == q('tbl'):
            rows = []
            for tr in (x for x in el.iter(q('tr')) if nearest(x, q('tbl')) is el):
                row = []
                for c, span in cells(tr):
                    text = ' / '.join(t for t in (marked(d, p, pictures).strip().replace('\n', ' ') for p in c.iter(q('p'))) if t)
                    row += [text.replace('|', '\\|')] + [''] * (span - 1)
                rows.append(row)
            wide = max((len(r) for r in rows), default=0)
            rows = [r + [''] * (wide - len(r)) for r in rows]
            if rows and wide:
                yield n, '\n'.join('| ' + ' | '.join(r) + ' |' for r in rows[:1]) + '\n|' + ' --- |' * wide + ''.join('\n| ' + ' | '.join(r) + ' |' for r in rows[1:]), True
            else:
                yield n, '', True
            continue
        text = marked(d, el, pictures)
        level, item = look.level(el), look.item(el)
        # Inside a document a line may begin with a sign that Markdown would take for its own.
        if level and text.strip():
            bare = re.sub(r'^(\*\*|\*)(.*)\1$', r'\2', text.strip(), flags=re.S)
            text = '#' * level + ' ' + bare.replace('\n', ' ')
        elif item and text.strip():
            text = '  ' * item[0] + ('1. ' if item[1] else '- ') + text.strip()
        yield n, text, False


def nearest(x, tag):
    x = x.getparent()
    while x is not None and x.tag != tag:
        x = x.getparent()
    return x


def read_word():
    d = word(job['file'])
    pictures = Pictures()
    out, all_ = [], list(blocks(d, pictures))
    first, room = max(1, int(job.get('from', 1))), int(job.get('room', 14000))
    for n, text, table in all_:
        if n < first:
            continue
        if out and room <= 0:
            break
        out.append({'n': n, 'text': text, 'table': table})
        room -= len(text) + 8
    heads = []
    for s in d.sections:
        for where, part in (('header', s.header), ('footer', s.footer)):
            text = ' '.join(plain(p._p) for p in part.paragraphs).strip() if not part.is_linked_to_previous else ''
            if text and [where, text] not in heads:
                heads.append([where, text[:300]])
    boxes = [t for t in (''.join(x.text or '' for x in b.iter(q('t'))) for b in d.element.body.iter(q('txbxContent')) if nearest(b, q('txbxContent')) is None) if t]
    left = None
    want = job.get('pictures')
    if want is not None:
        left = []
        for n in places(want, len(pictures.parts), 'picture')[:int(job.get('most', 4))] if pictures.parts else []:
            part = pictures.parts[n]
            name = pictures.names[part.partname]
            open(name, 'wb').write(part.blob)
            left.append(name)
    return {'blocks': len(all_), 'text': out, 'heads': heads[:10], 'boxes': [b[:500] for b in dict.fromkeys(boxes)][:20], 'pictures': len(pictures.parts), 'left': left,
            'tracked': next(d.element.body.iter(q('ins'), q('del')), None) is not None, 'title': (d.core_properties.title or '')[:200]}


# -- writing --

INK, SOFT, LINE, SHADE = '1F2933', '52606D', 'CBD2D9', 'EEF2F6'
FIT = {  # size, bold, colour, space before and after
    1: (22, True, '0B4F6C', 0, 10), 2: (16, True, '0B4F6C', 16, 6), 3: (13, True, INK, 12, 4), 4: (11.5, True, INK, 10, 3), 5: (11, True, SOFT, 8, 2), 6: (11, False, SOFT, 8, 2)}


def el(tag, **keys):
    from docx.oxml import OxmlElement
    x = OxmlElement('w:' + tag)
    for k, v in keys.items():
        x.set(q(k), str(v))
    return x


def font(pr, latin='Calibri', other='Arial', size=None, bold=None, color=None):
    """Settings of letters for both writings: Word keeps a second set of them for Kurdish."""
    for tag in ('rFonts', 'sz', 'szCs', 'b', 'bCs', 'color') if size is not None else ('rFonts',):
        for x in pr.findall(q(tag)):
            pr.remove(x)
    add = [el('rFonts', ascii=latin, hAnsi=latin, eastAsia=latin, cs=other)]
    if size is not None:
        add += [el('b', val=int(bool(bold))), el('bCs', val=int(bool(bold)))]
        if color:
            add.append(el('color', val=color))
        add += [el('sz', val=int(size * 2)), el('szCs', val=int(size * 2))]
    for x in add:
        put(pr, x)


ORDER = {
    'rPr': 'rStyle rFonts b bCs i iCs caps smallCaps strike dstrike outline shadow emboss imprint noProof snapToGrid vanish webHidden color spacing w kern position sz szCs highlight u effect bdr shd fitText vertAlign rtl cs em lang eastAsianLayout specVanish oMath'.split(),
    'pPr': 'pStyle keepNext keepLines pageBreakBefore framePr widowControl numPr suppressLineNumbers pBdr shd tabs suppressAutoHyphens kinsoku wordWrap overflowPunct topLinePunct autoSpaceDE autoSpaceDN bidi adjustRightInd snapToGrid spacing ind contextualSpacing mirrorIndents suppressOverlap jc textDirection textAlignment textboxTightWrap outlineLvl divId cnfStyle rPr sectPr pPrChange'.split(),
}


def put(pr, x):
    """Word refuses a file whose settings stand in another order than it expects."""
    order = ORDER[pr.tag.split('}')[1]]
    name = lambda e: e.tag.split('}')[1]
    for old in pr.findall(x.tag):
        pr.remove(old)
    at = order.index(name(x))
    for i, e in enumerate(pr):
        if name(e) in order and order.index(name(e)) > at:
            pr.insert(i, x)
            return x
    pr.append(x)
    return x


def props(x, tag):
    pr = x.find(q(tag))
    if pr is None:
        pr = el(tag)
        x.insert(0, pr)
    return pr


def point(p, right):
    """Which side a paragraph begins on."""
    pr = props(p, 'pPr')
    for x in pr.findall(q('bidi')):
        pr.remove(x)
    if right:
        put(pr, el('bidi'))


def pieces(text):
    """A text in runs of one direction each: spaces and signs go with what stands before them."""
    out = []
    for c in text:
        way = True if RTL.match(c) else False if LTR.match(c) else None
        if c.isdigit():
            way = bool(out and out[-1][0]) if out else None
        if not out:
            out.append([way, c])
        elif way is None or out[-1][0] is None or way == out[-1][0]:
            out[-1] = [out[-1][0] if way is None else way, out[-1][1] + c]
        else:
            out.append([way, c])
    return out


def runs(text, pr=None):
    """Runs for a text, each told which way it goes, with the settings of pr."""
    for way, part in pieces(text):
        r = el('r')
        p = copy.deepcopy(pr) if pr is not None else el('rPr')
        for x in p.findall(q('rtl')):
            p.remove(x)
        if way:
            put(p, el('rtl'))
        if len(p):
            r.append(p)
        for bit in re.split(r'([\n\t])', part):
            if bit == '\n':
                r.append(el('br'))
            elif bit == '\t':
                r.append(el('tab'))
            elif bit:
                t = el('t')
                t.text = bit
                t.set('{http://www.w3.org/XML/1998/namespace}space', 'preserve')
                r.append(t)
        yield r


def bare(text):
    """Without the letters that no XML file may hold."""
    return re.sub('[\x00-\x08\x0b\x0c\x0e-\x1f\ufffe\uffff]', '', text)


def spell(d, p, spans, base=None):
    """Adds words to a paragraph, each with its look on top of base."""
    for s in spans:
        pr = copy.deepcopy(base) if base is not None else el('rPr')
        for key, tags in (('b', ('b', 'bCs')), ('i', ('i', 'iCs')), ('s', ('strike',))):
            if s.get(key):
                for tag in tags:
                    put(pr, el(tag))
        if s.get('c'):
            put(pr, el('rFonts', ascii='Consolas', hAnsi='Consolas', cs='Courier New'))
            put(pr, el('shd', val='clear', color='auto', fill=SHADE))
        home = p
        if s.get('url'):
            put(pr, el('color', val='0B5CAD'))
            put(pr, el('u', val='single'))
            home = el('hyperlink')
            home.set(R + 'id', d.part.relate_to(s['url'], 'http://schemas.openxmlformats.org/officeDocument/2006/relationships/hyperlink', is_external=True))
            p.append(home)
        for r in runs(bare(s['t']), pr):
            home.append(r)


class Lists:
    """Real lists of Word. Each list that begins anew counts from one."""

    def __init__(self, d):
        self.root = d.part.numbering_part.element
        self.kinds = {}

    def make(self, kind):
        ids = [int(x.get(q('abstractNumId'))) for x in self.root.iter(q('abstractNum'))]
        a = el('abstractNum', abstractNumId=max(ids, default=-1) + 1)
        a.append(el('multiLevelType', val='hybridMultilevel'))
        for n in range(6):
            l = el('lvl', ilvl=n)
            l.extend([el('start', val=1), el('numFmt', val=kind), el('lvlText', val='•◦▪'[n % 3] if kind == 'bullet' else f'%{n + 1}.'), el('lvlJc', val='left')])
            pr = el('pPr')
            pr.append(el('ind', left=n * 425 + 510, hanging=340))
            l.append(pr)
            a.append(l)
        first = self.root.find(q('num'))
        self.root.append(a) if first is None else first.addprevious(a)
        return a.get(q('abstractNumId'))

    def new(self, kind):
        if kind not in self.kinds:
            self.kinds[kind] = self.make(kind)
        n = max([int(x.get(q('numId'))) for x in self.root.iter(q('num'))], default=0) + 1
        num = el('num', numId=n)
        num.append(el('abstractNumId', val=self.kinds[kind]))
        if kind != 'bullet':
            for i in range(6):
                o = el('lvlOverride', ilvl=i)
                o.append(el('startOverride', val=1))
                num.append(o)
        self.root.append(num)
        return n


def text_of(spans):
    return ''.join(s['t'] for s in spans)


def compose(d, todo, fresh, size=11, like=None):
    """Blocks as Word has them. fresh: the document is ours, so its look is too. like: the paragraph beside which they stand."""
    lists, out, now = None, [], {}
    styles = {s.name.lower(): s.style_id for s in d.styles if s.type == 1}
    wide = (d.sections[-1].page_width or 11906 * 635) - (d.sections[-1].left_margin or 0) - (d.sections[-1].right_margin or 0)
    base = None
    if like is not None:
        r = next(own(like, q('r')), None)
        base = r.find(q('rPr')) if r is not None else None

    def para(spans, right=None, **how):
        p = el('p')
        pr = props(p, 'pPr')
        for k, v in how.items():
            put(pr, v)
        point(p, rtl(text_of(spans)) if right is None else right)
        spell(d, p, spans, None if fresh or 'pStyle' in how else base)
        if not len(pr):
            p.remove(pr)
        out.append(p)
        return p

    for b in todo:
        kind = b['kind']
        if kind != 'item':
            now = {}
        if kind == 'head':
            style = styles.get(f'heading {b["level"]}')
            if style:
                para(b['spans'], pStyle=el('pStyle', val=style))
            else:
                para([{**s, 'b': True} for s in b['spans']], keepNext=el('keepNext'))
        elif kind == 'words':
            para(b['spans'])
        elif kind == 'item':
            lists = lists or Lists(d)
            want = 'bullet' if b['mark'] == '•' else 'decimal'
            depth = min(5, b['depth'])
            for k in [k for k in now if k > depth]:
                del now[k]
            if depth not in now or now[depth][0] != want:
                now[depth] = (want, lists.new(want))
            n = el('numPr')
            n.extend([el('ilvl', val=depth), el('numId', val=now[depth][1])])
            para(b['spans'], numPr=n, spacing=el('spacing', after=60), contextualSpacing=el('contextualSpacing'))
        elif kind == 'quote':
            right = rtl(text_of(b['spans']))
            edge = el('pBdr')
            edge.append(el('right' if right else 'left', val='single', sz=18, space=10, color=LINE))
            para([{**s, 'i': True} for s in b['spans']], pBdr=edge, ind=el('ind', left=300, right=300))
        elif kind == 'code':
            lines = b['text'].split('\n')
            for i, line in enumerate(lines):
                para([{'t': line, 'c': True}] if line else [], False, shd=el('shd', val='clear', color='auto', fill=SHADE), spacing=el('spacing', before=0, after=120 if i == len(lines) - 1 else 0, line=240, lineRule='auto'))
        elif kind == 'rule':
            edge = el('pBdr')
            edge.append(el('bottom', val='single', sz=6, space=1, color=LINE))
            para([], pBdr=edge)
        elif kind == 'page':
            p = para([], False)
            r = el('r')
            r.append(el('br', type='page'))
            p.append(r)
        elif kind == 'picture':
            p = para([], False, jc=el('jc', val='center'))
            from docx.shared import Emu
            from docx.text.run import Run
            r = el('r')
            p.append(r)
            try:
                shape = Run(r, d.paragraphs[0] if d.paragraphs else d._body).add_picture(b['file'])
            except Exception as e:
                raise Refuse(f'The picture {b["name"]} could not be put in ({type(e).__name__}).')
            part = min(1.0, max(0.05, float(b.get('wide') or 0) / 100)) if b.get('wide') else None
            to = int(wide * part) if part else min(int(wide), shape.width)
            tall = int(shape.height * to / shape.width)
            most = int(((d.sections[-1].page_height or 16838 * 635) - (d.sections[-1].top_margin or 0) - (d.sections[-1].bottom_margin or 0)) * 0.9)
            if tall > most:
                to, tall = int(to * most / tall), most
            shape.width, shape.height = Emu(to), Emu(tall)
            if b.get('say'):
                shape._inline.docPr.set('descr', b['say'])
        elif kind == 'table':
            out.append(table(d, b['rows'], wide))
            para([], False, spacing=el('spacing', before=0, after=0, line=120, lineRule='exact'))
    return out


def table(d, rows, wide):
    right = rtl(' '.join(text_of(c) for r in rows for c in r))
    n = max(len(r) for r in rows)
    # Columns get room by what stands in them, none too thin to read.
    want = [max(4, min(40, max(len(text_of(r[i])) if i < len(r) else 0 for r in rows))) for i in range(n)]
    want = [w / sum(want) for w in want]
    want = [max(w, 0.5 / n) for w in want]
    size = [int(wide / 635 * w / sum(want)) for w in want]
    t = el('tbl')
    pr = el('tblPr')
    if right:
        pr.append(el('bidiVisual'))
    pr.extend([el('tblW', w=sum(size), type='dxa'), el('tblLayout', type='fixed')])
    edge = el('tblBorders')
    edge.extend([el(k, val='single', sz=4, space=0, color=LINE) for k in ('top', 'left', 'bottom', 'right', 'insideH', 'insideV')])
    pr.insert(len(pr) - 1, edge)
    margin = el('tblCellMar')
    margin.extend([el('top', w=60, type='dxa'), el('left', w=110, type='dxa'), el('bottom', w=60, type='dxa'), el('right', w=110, type='dxa')])
    pr.append(margin)
    t.append(pr)
    grid = el('tblGrid')
    grid.extend([el('gridCol', w=s) for s in size])
    t.append(grid)
    for y, row in enumerate(rows):
        tr = el('tr')
        trpr = el('trPr')
        trpr.append(el('cantSplit'))
        if y == 0:
            trpr.append(el('tblHeader'))
        tr.append(trpr)
        for i in range(n):
            c = el('tc')
            cpr = el('tcPr')
            cpr.append(el('tcW', w=size[i], type='dxa'))
            if y == 0:
                cpr.append(el('shd', val='clear', color='auto', fill=SHADE))
            c.append(cpr)
            p = el('p')
            put(props(p, 'pPr'), el('spacing', before=0, after=0))
            spans = row[i] if i < len(row) else []
            # A number in a Kurdish table stands on the same side as the words.
            way = side(text_of(spans))
            point(p, right if way is None else way)
            if right and way is False:
                put(props(p, 'pPr'), el('jc', val='right'))
            spell(d, p, [{**s, 'b': True} for s in spans] if y == 0 else spans)
            c.append(p)
            tr.append(c)
        t.append(tr)
    return t


PAPER = {'a4': (11906, 16838), 'a5': (8391, 11906), 'letter': (12240, 15840), 'a3': (16838, 23811)}


def make_word():
    import docx
    from docx.shared import Twips
    d = docx.Document()
    b = d.element.body
    for x in [x for x in b if x.tag != q('sectPr')]:
        b.remove(x)
    s = d.sections[0]
    wide, high = PAPER[job.get('paper', 'a4')]
    if job.get('wide'):
        wide, high = high, wide
        from docx.enum.section import WD_ORIENT
        s.orientation = WD_ORIENT.LANDSCAPE
    s.page_width, s.page_height = Twips(wide), Twips(high)
    edge = Twips(int(min(wide, high) * 0.1))
    s.left_margin = s.right_margin = s.top_margin = s.bottom_margin = edge
    size = float(job.get('size') or 11)
    todo = job['blocks']
    words_ = ' '.join(text_of(x['spans']) for x in todo if 'spans' in x) + ' '.join(text_of(c) for x in todo if 'rows' in x for r in x['rows'] for c in r)
    right = len(RTL.findall(words_)) > len(LTR.findall(words_))
    defaults = d.styles.element.find(f'{q("docDefaults")}/{q("rPrDefault")}/{q("rPr")}')
    font(defaults)
    put(defaults, el('lang', val='en-US', eastAsia='en-US', bidi='ku-Arab-IQ'))
    for st in d.styles:
        if st.type != 1:
            continue
        name = st.name.lower()
        m = re.fullmatch(r'heading ([1-6])', name)
        pr = props(st.element, 'rPr') if st.element.find(q('rPr')) is not None else None
        if name == 'normal':
            if pr is None:
                pr = el('rPr')
                st.element.append(pr)
            font(pr, size=size, bold=False, color=INK)
            pp = st.element.find(q('pPr'))
            if pp is None:
                pp = el('pPr')
                st.element.find(q('rPr')).addprevious(pp)
            put(pp, el('spacing', before=0, after=120, line=300, lineRule='auto'))
        elif m:
            big, bold, ink, over, under = FIT[int(m[1])]
            font(pr, size=big * size / 11, bold=bold, color=ink)
            put(props(st.element, 'pPr') if st.element.find(q('pPr')) is not None else el('pPr'), el('spacing', before=int(over * 20), after=int(under * 20), line=276, lineRule='auto'))
    sect = b.find(q('sectPr'))
    if right:
        from docx.oxml.ns import qn
        x = el('bidi')
        grid = sect.find(qn('w:docGrid'))
        sect.append(x) if grid is None else grid.addprevious(x)
    for x in compose(d, todo, True, size):
        sect.addprevious(x)
    if job.get('head'):
        p = s.header.paragraphs[0]._p
        for r in runs(bare(job['head']), small(size)):
            p.append(r)
        point(p, rtl(job['head']))
    if job.get('numbers', True):
        p = s.footer.paragraphs[0]._p
        put(props(p, 'pPr'), el('jc', val='center'))
        for kind, text in (('begin', None), (None, ' PAGE '), ('end', None)):
            r = el('r')
            r.append(small(size))
            if kind:
                r.append(el('fldChar', fldCharType=kind))
            else:
                t = el('instrText')
                t.text = text
                r.append(t)
            p.append(r)
    title = next((text_of(x['spans']) for x in todo if x['kind'] == 'head'), '')
    d.core_properties.title, d.core_properties.author, d.core_properties.comments = bare(title)[:200], '', ''
    d.save('out.docx')
    return {'blocks': len(todo)}


def small(size):
    pr = el('rPr')
    put(pr, el('color', val=SOFT))
    put(pr, el('sz', val=int((size - 2) * 2)))
    put(pr, el('szCs', val=int((size - 2) * 2)))
    return pr


def swap(p, old, new, every):
    """Puts new in the place of old inside one paragraph and leaves the look of every other letter as it is."""
    done = 0
    at = 0
    while True:
        parts = []
        for r in own(p, q('r')):
            parts += [x for x in r if x.tag in (q('t'), q('tab'), q('br'), q('cr'), q('noBreakHyphen')) and not (x.tag == q('br') and x.get(q('type')))]
        texts = [(x.text or '') if x.tag == q('t') else '-' if x.tag == q('noBreakHyphen') else '\t' if x.tag == q('tab') else '\n' for x in parts]
        at = ''.join(texts).find(old, at)
        if at < 0:
            return done
        end, pos, first = at + len(old), 0, None
        for x, t in zip(parts, texts):
            a, b = max(at, pos), min(end, pos + len(t))
            if a < b:
                keep = t[:a - pos], t[b - pos:]
                if x.tag != q('t'):
                    if first is None:
                        y = el('t')
                        x.addprevious(y)
                        x.getparent().remove(x)
                        x = y
                    else:
                        x.getparent().remove(x)
                if x.tag == q('t'):
                    x.text = keep[0] + (new if first is None else '') + keep[1]
                    x.set('{http://www.w3.org/XML/1998/namespace}space', 'preserve')
                    first = first if first is not None else x
            pos += len(t)
        tidy(first.getparent())
        at += len(new)
        done += 1
        if not every:
            return done


def tidy(r):
    """A run whose words changed gets their direction, in several runs if they have two."""
    text = said(r)
    others = [x for x in r if x.tag not in (q('rPr'), q('t'), q('tab'), q('br'), q('cr'))]
    parts = pieces(text)
    was = on(r.find(q('rPr')), 'rtl')
    if others or any(x.get(q('type')) for x in r.findall(q('br'))) or (len(parts) == 1 and '\n' not in text and '\t' not in text and bool(parts[0][0]) == was):
        return
    for x in runs(text, r.find(q('rPr'))):
        r.addprevious(x)
    r.getparent().remove(r)


def turned(p, before):
    """A paragraph that is now in the other writing begins on the other side."""
    now = plain(p)
    if side(now) is not None and rtl(now) != rtl(before):
        point(p, rtl(now))


def edit_word():
    d = word(job['file'])
    told = []
    # Numbers stay those that the person read, whatever a step before added or took away.
    was = body(d)
    after = {}

    def find(s, key='at'):
        n = int(s.get(key) or 0)
        if not 1 <= n <= len(was):
            raise Refuse(f'There is no part {n}: the document has {len(was)}. Read it again.')
        if was[n - 1].getparent() is None:
            raise Refuse(f'Part {n} was taken out by a step before.')
        return was[n - 1]

    for i, s in enumerate(job['steps'], 1):
        do = s['do']
        if do == 'replace':
            old, new = s['old'], bare(s['new'])
            if not old:
                raise Refuse('old is empty.')
            places_ = [p for p in d.element.body.iter(q('p'))]
            for sec in d.sections:
                for part in (sec.header, sec.footer, sec.first_page_header, sec.first_page_footer):
                    if not part.is_linked_to_previous:
                        places_ += [p for p in part._element.iter(q('p')) if all(p is not x for x in places_)]
            count = sum(plain(p).count(old) for p in places_)
            if count == 0:
                loose = re.sub(r'\s+', ' ', old).strip()
                near = next((plain(p) for p in places_ if loose in re.sub(r'\s+', ' ', plain(p))), None)
                raise Refuse(f'"{old[:80]}" does not stand in the document inside one paragraph. ' + (f'It has: "{near[:200]}". Copy it exactly.' if near else 'Give the words alone, without the signs of Markdown.'))
            if count > 1 and not s.get('all'):
                raise Refuse(f'"{old[:80]}" stands there {count} times. Give more of the words around it, or set all.')
            for p in places_:
                before = plain(p)
                if old in before:
                    swap(p, old, new, True)
                    turned(p, before)
            told.append(f'{count} × replaced')
        elif do == 'set':
            p = find(s)
            if p.tag != q('p'):
                raise Refuse(f'Part {s["at"]} is a table. Change one cell of it with cell.')
            todo = s['blocks']
            first = todo[0] if todo else None
            if first and len(todo) == 1 and first['kind'] in ('words', 'head', 'item', 'quote'):
                r = next(own(p, q('r')), None)
                base = copy.deepcopy(r.find(q('rPr'))) if r is not None and r.find(q('rPr')) is not None else None
                before = plain(p)
                for x in [x for x in p if x.tag != q('pPr')]:
                    p.remove(x)
                spell(d, p, first['spans'], base)
                turned(p, before)
            else:
                new = compose(d, todo, False, like=p)
                for x in new:
                    p.addprevious(x)
                keep = p.find(f'{q("pPr")}/{q("sectPr")}')
                if keep is None:
                    p.getparent().remove(p)
                else:
                    for x in [x for x in p if x.tag != q('pPr')]:
                        p.remove(x)
            told.append(f'part {s["at"]} written anew')
        elif do == 'insert':
            n = int(s.get('at') or 0)
            new = compose(d, s['blocks'], False, like=find(s) if n and find(s).tag == q('p') and not Look(d).level(find(s)) else None)
            if n == 0:
                spot = was[0] if was and was[0].getparent() is not None else None
                for x in new:
                    spot.addprevious(x) if spot is not None else d.element.body.insert(len(d.element.body) - 1, x)
            else:
                last = after.get(n, find(s))
                for x in new:
                    last.addnext(x)
                    last = x
                after[n] = last
            told.append(f'{len(s["blocks"])} part(s) put in after {n}' if n else f'{len(s["blocks"])} part(s) put in at the beginning')
        elif do == 'remove':
            for n in sorted(set(places(s.get('at'), len(was), 'part'))):
                x = find({'at': n + 1})
                if x.find(f'{q("pPr")}/{q("sectPr")}') is not None:
                    for y in [y for y in x if y.tag != q('pPr')]:
                        x.remove(y)
                else:
                    x.getparent().remove(x)
            told.append(f'part(s) {s["at"]} taken out')
        elif do in ('cell', 'row'):
            t = find(s)
            if t.tag != q('tbl'):
                raise Refuse(f'Part {s["at"]} is not a table.')
            rows = [x for x in t.iter(q('tr')) if nearest(x, q('tbl')) is t]
            y = int(s.get('row') or (len(rows) if do == 'row' else 0))
            if not 1 <= y <= len(rows):
                raise Refuse(f'The table has {len(rows)} rows, and no row {y}.')
            if do == 'row':
                # A new row looks like the one before it.
                new = copy.deepcopy(rows[y - 1])
                for x in new.findall(f'{q("trPr")}/{q("tblHeader")}'):
                    x.getparent().remove(x)
                rows[y - 1].addnext(new)
                row, texts = new, s.get('cells') or []
                have = list(cells(row))
                if len(texts) > len(have):
                    raise Refuse(f'The row has {len(have)} cells, and {len(texts)} were given.')
                todo = [(c, texts[i] if i < len(texts) else []) for i, (c, _) in enumerate(have)]
                told.append(f'a row put in after row {y} of the table at {s["at"]}')
            else:
                x, at, hit = int(s.get('column') or 0), 1, None
                for c, span in cells(rows[y - 1]):
                    if at <= x < at + span:
                        hit = c
                    at += span
                if hit is None:
                    raise Refuse(f'Row {y} has {at - 1} columns, and no column {x}.')
                todo = [(hit, s['spans'])]
                told.append(f'row {y}, column {x} of the table at {s["at"]} written')
            for c, spans in todo:
                ps = c.findall(q('p'))
                p = ps[0] if ps else el('p')
                if not ps:
                    c.append(p)
                r = next(own(p, q('r')), None)
                base = copy.deepcopy(r.find(q('rPr'))) if r is not None and r.find(q('rPr')) is not None else None
                before = plain(p)
                for x in ps[1:]:
                    c.remove(x)
                for x in [x for x in p if x.tag != q('pPr')]:
                    p.remove(x)
                spell(d, p, spans, base)
                turned(p, before)
    if not body(d):
        raise Refuse('That would leave nothing in the document.')
    d.save('out.docx')
    return {'told': told, 'blocks': len(body(d))}


answer(read_word=read_word, edit_word=edit_word, make_word=make_word)
