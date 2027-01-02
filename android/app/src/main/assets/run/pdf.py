# The PDF half of paper.py, which stands before it when it runs.

def reader(path):
    import logging
    import pypdf
    logging.getLogger('pypdf').setLevel(logging.ERROR)
    try:
        r = pypdf.PdfReader(path, strict=False)
        if r.is_encrypted and not r.decrypt(''):
            raise Refuse('This PDF is locked with a password.')
        len(r.pages)
        return r
    except Refuse:
        raise
    except Exception as e:
        if 'crypt' in str(e).lower() or 'AES' in str(e):
            raise Refuse('This PDF is encrypted, so its text cannot be read or changed here. Its pages may still be seen.')
        raise Refuse(f'This PDF is damaged and cannot be read ({type(e).__name__}).')


MIRROR = str.maketrans('()[]{}<>«»‹›', ')(][}{><»«›‹')


def spoken(line):
    """A line as it stands on the page, in the order in which it is read. Producers store Arabic letters in many ways; where they stand is sure."""
    if not RTL.search(line):
        return line
    # A sign for two joined letters holds them in reading order, and is turned round with the rest.
    line = ''.join(n[::-1] if len(n) > 1 and RTL.search(n) else n for n in (unicodedata.normalize('NFKC', c) for c in line))
    if len(RTL.findall(line)) < len(LTR.findall(line)):
        return re.sub(r'[\u0590-\u08ff](?:[\u0590-\u08ff\u200c]| (?! ))*[\u0590-\u08ff]', lambda m: m[0][::-1], line)
    line = line[::-1].translate(MIRROR)
    # Latin words and numbers run the other way, also inside such a line.
    run = r'[A-Za-z0-9\u00c0-\u02af\u0660-\u0669\u06f0-\u06f9]'
    line = re.sub(rf'{run}(?:(?:(?!  )[^\u0590-\u065f\u066a-\u06ef\u06fa-\u08ff«»])*{run})?', lambda m: m[0][::-1].translate(MIRROR), line)
    # Some producers store signs that come in pairs the other way round.
    for x, y in ('()', '[]', '«»'):
        if 0 <= line.find(y) < (line.find(x) + 1 or len(line) + 1) - 1:
            line = line.translate(str.maketrans(x + y, y + x))
    return line


def flow(content, res, fonts, left, pdf, deep=0):
    """The operations of a page together with those of the parts that it places on itself. Every part has fonts of its own, so each of these gets a name of its own."""
    from pypdf import _page
    from pypdf.generic import ContentStream, NameObject
    tag = f'/{len(fonts)}'
    for name, font in _page._create_fonts(_page._get_font_resources(res)).items():
        fonts[tag + name] = font
    fonts[tag] = None
    parts = res.get('/XObject')
    parts = parts.get_object() if parts is not None else {}
    open_ = 0
    for args, op in content:
        if op == b'Tf' and len(args) > 1:
            args = [NameObject(tag + args[0]), args[1]]
        elif op == b'Do' and args and deep < 6 and left[0] > 0:
            part = parts.get(args[0])
            part = part.get_object() if part is not None else {}
            if part.get('/Subtype') == '/Form':
                left[0] -= 1
                own = part.get('/Resources')
                yield [], b'q'
                yield list(part.get('/Matrix', [1, 0, 0, 1, 0, 0])), b'cm'
                yield from flow(ContentStream(part, pdf, 'bytes').operations, own.get_object() if own is not None else res, fonts, left, pdf, deep + 1)
                yield [], b'Q'
                continue
        elif op == b'q':
            open_ += 1
        elif op == b'Q':
            if not open_:
                continue
            open_ -= 1
        yield args, op
    for _ in range(open_):
        yield [], b'Q'


def steps(ops):
    """The operations of a page, with every piece of text followed by exactly one move, which is what the reader under bits needs to know where the next piece begins."""
    from pypdf.generic import ArrayObject
    for args, op in ops:
        if op == b'"' and len(args) > 2:
            yield args[:1], b'Tw'
            yield args[1:2], b'Tc'
        if op in (b"'", b'"'):
            yield [], b'T*'
        if op in (b'Tj', b"'", b'"') and args:
            args, op = [[args[-1]]], b'TJ'
        if op != b'TJ' or not args:
            yield args, op
            continue
        out = ArrayObject()
        for x in args[0]:
            if not isinstance(x, (int, float)):
                out += [x, 0]
            elif out:
                out[-1] = float(out[-1] + x)
            else:
                out.append(x)
        yield [out], op


def bits(page):
    """Every piece of text on a page with the place where it stands: (slant, x, end, y, height, text). The places of slanted text are those on a page turned to it."""
    import math
    from pypdf import _page
    from pypdf._text_extraction._layout_mode import _fixed_width_page as inner
    from pypdf.generic import ContentStream

    class State(inner.TextStateManager):
        def text_state_params(self, *args):
            t = super().text_state_params(*args)
            t.real = self.effective_transform
            return t
    fonts = {}
    # All of it is gone through first, so that every font is known.
    ops = list(flow(ContentStream(page['/Contents'].get_object(), page.pdf, 'bytes').operations, _page._get_page_resources(page), fonts, [400], page.pdf))
    fonts = {n: f for n, f in fonts.items() if f is not None}
    for f in fonts.values():
        for k, v in f.character_map.items():
            if len(v) > 1 and RTL.search(v):
                f.character_map[k] = v[::-1]
    state, out = State(), []
    ops = iter(steps(ops))
    for operands, op in ops:
        if op in (b'BT', b'q'):
            out += inner.recurse_to_target_op(ops, state, b'ET' if op == b'BT' else b'Q', fonts, False)[1]
        elif op == b'Tf':
            inner.set_font_operation(state, fonts, operands)
        elif op == b'cm':
            state.add_cm(*operands)
        else:
            state.set_state_param(op, operands)

    def place(t):
        a, b, c, d, x, y = t.real
        turn = math.atan2(b, a)
        slant = round(math.degrees(turn)) % 360
        if not slant:
            return 0, t.tx, t.displaced_tx, t.ty, abs(t.font_height) or 1, t.text
        along, up = x * math.cos(turn) + y * math.sin(turn), y * math.cos(turn) - x * math.sin(turn)
        return slant, along, along + t.word_tx(t.value) * math.hypot(a, b), up, abs(t.font_size) * math.hypot(c, d) or 1, t.text
    return [place(t) for t in out if t.font.interpretable and t.text]


def rows(bits):
    """Pieces of one slant as lines."""
    rows = []
    for b in sorted(bits, key=lambda b: -b[2]):
        # What stands a little higher or lower belongs to the same line.
        if rows and abs(rows[-1][0][2] - b[2]) < 0.45 * min(rows[-1][0][3], b[3]):
            rows[-1].append(b)
        else:
            rows.append([b])
    lines, last = [], None
    for row in rows:
        row.sort(key=lambda b: b[0])
        text, end = '', None
        for x, to, y, high, t in row:
            gap = 0 if end is None else (x - end) / high
            text += ('  ' if gap > 1.4 else ' ' if gap > 0.16 and text[-1:] != ' ' and t[:1] != ' ' else '') + t
            end = to if end is None else max(end, to)
        text = re.sub(r'\s{2,}', '  ', spoken(text).strip())
        if not text:
            continue
        if last is not None and last - row[0][2] > 1.9 * row[0][3]:
            lines.append('')
        lines.append(text)
        last = row[0][2]
    return '\n'.join(lines)


def words(page):
    """What is written on a page, line by line, with two spaces between columns that stand apart."""
    try:
        whole = unicodedata.normalize('NFKC', page.extract_text() or '').strip()
    except Exception:
        whole = ''
    try:
        slants = {}
        for slant, *b in bits(page):
            slants.setdefault(slant, []).append(b)
        # What is written across the page, such as a watermark, comes after the text and not between its lines.
        most = sorted(slants.values(), key=lambda bs: -sum(len(b[4].strip()) for b in bs))
        text = '\n\n'.join(filter(None, map(rows, most)))
    except Exception:
        text = ''
    # Where too much is missing, the plain way has found more.
    return text if len(re.sub(r'\s', '', text)) >= 0.7 * len(re.sub(r'\s', '', whole)) else whole


KIND = {'/Tx': 'text', '/Btn': 'check', '/Ch': 'choice', '/Sig': 'signature'}


def walk(r):
    """Every place of a form on a page: its full name, its own and its inherited settings."""
    for n, page in enumerate(r.pages):
        for a in page.get('/Annots') or []:
            a = a.get_object()
            if a.get('/Subtype') != '/Widget':
                continue
            name, at, seen, all_ = [], a, 0, {}
            while at is not None and seen < 20:
                if '/T' in at:
                    name.insert(0, str(at['/T']))
                for k in ('/FT', '/Ff', '/V', '/Opt', '/MaxLen', '/DA', '/Q'):
                    if k in at:
                        all_.setdefault(k, at[k])
                at = at.get('/Parent')
                at = at.get_object() if at is not None else None
                seen += 1
            yield n, page, a, '.'.join(name), all_


def states(a):
    n = (a.get('/AP') or {}).get('/N')
    n = n.get_object() if n is not None else {}
    return [str(k)[1:] for k in n if str(k) != '/Off'] if not hasattr(n, 'get_data') else []


def form(r):
    out = {}
    for n, page, a, name, s in walk(r):
        kind = KIND.get(s.get('/FT'), 'other')
        flags = int(s.get('/Ff') or 0)
        if kind == 'check' and flags & 1 << 16:
            continue
        f = out.setdefault(name, {'name': name, 'kind': 'radio' if kind == 'check' and flags & 1 << 15 else kind, 'page': n + 1, 'choices': []})
        v = s.get('/V')
        f['value'] = '' if v is None else str(v).removeprefix('/')
        if kind == 'check':
            f['choices'] += [c for c in states(a) if c not in f['choices']]
        elif '/Opt' in s:
            f['choices'] = [str(o[-1]) if isinstance(o, list) else str(o) for o in (x.get_object() for x in s['/Opt'])][:40]
    return list(out.values())


def read_pdf():
    r = reader(job['file'])
    last = len(r.pages)
    first = max(1, int(job.get('from', 1)))
    if first > last:
        raise Refuse(f'There is no page {first}: there are {last}.')
    room, pages = int(job.get('room', 14000)), []
    for n in range(first, last + 1):
        text = words(r.pages[n - 1])
        if pages and len(text) > room:
            break
        pages.append({'n': n, 'text': text[:60000], 'pictures': bool((r.pages[n - 1].get('/Resources') or {}).get('/XObject'))})
        room -= len(text)
        if room <= 0:
            break
    title = (r.metadata.title if r.metadata else None) or ''
    return {'pages': last, 'text': pages, 'fields': form(r)[:200] if first == 1 else [], 'title': str(title)[:200]}


def writer(r):
    import pypdf
    w = pypdf.PdfWriter()
    w.clone_document_from_reader(r)
    return w


def save(w):
    w.compress_identical_objects(remove_unreferenced=True)
    w.write('out.pdf')
    return {'pages': len(w.pages)}


def choose(w, order):
    """Only these pages, in this order. A page may come twice."""
    import pypdf
    if order == list(range(len(w.pages))):
        return w
    b = io.BytesIO()
    w.write(b)
    r = pypdf.PdfReader(b)
    out = pypdf.PdfWriter()
    out.append(r, pages=order, import_outline=len(set(order)) == len(order))
    if w.metadata:
        out.add_metadata({k: v for k, v in w.metadata.items() if isinstance(v, str)})
    return out


def arrange():
    """Steps that move, turn, add and leave out whole pages."""
    w = writer(reader(job['file']))
    for s in job['steps']:
        do, last = s['do'], len(w.pages)
        if do == 'pages':
            w = choose(w, places(s.get('pages'), last))
        elif do == 'remove':
            gone = set(places(s.get('pages'), last))
            if len(gone) == last:
                raise Refuse('That would leave no page at all.')
            w = choose(w, [n for n in range(last) if n not in gone])
        elif do == 'turn':
            by = int(s.get('by', 90))
            if by % 90:
                raise Refuse('A page can only be turned by 90, 180 or 270 degrees.')
            for n in places(s.get('pages'), last):
                w.pages[n].rotate(by)
        elif do == 'add':
            other = reader(s['file'])
            at = s.get('at')
            at = last if at in (None, '', 0) else int(at) - 1
            if not 0 <= at <= last:
                raise Refuse(f'at is the number that the first added page gets, from 1 to {last + 1}.')
            w.merge(at, other, pages=places(s.get('pages'), len(other.pages)), import_outline=False)
    return save(w)


def value(a, text):
    """Words inside one place of a form, when its own font has all the letters for them."""
    return not RTL.search(text) and all(ord(c) < 256 for c in text)


def fill():
    """Writes into a form. What the form's own font cannot show is given back, to be drawn by the app and put there by dress."""
    from pypdf.generic import NameObject, TextStringObject
    w = writer(reader(job['file']))
    want = {k: v for s in job['steps'] for k, v in s['fields'].items()}
    known = {f['name']: f for f in form(w)}
    for name in want:
        if name not in known:
            short = [k for k in known if k.split('.')[-1] == name]
            if len(short) != 1:
                raise Refuse(f'The form has no field named "{name}". It has: {", ".join(known) or "none"}.')
    want = {(k if k in known else next(x for x in known if x.split('.')[-1] == k)): v for k, v in want.items()}
    draw = []
    for n, page, a, name, s in walk(w):
        if name not in want:
            continue
        v, kind = want[name], known[name]['kind']
        home = a['/Parent'].get_object() if '/T' not in a and '/Parent' in a else a
        if kind == 'signature':
            raise Refuse(f'"{name}" is for a digital signature, which cannot be made here. A picture of a signature can be placed on the page.')
        if kind in ('check', 'radio'):
            has = states(a)
            if isinstance(v, bool) or str(v).lower() in ('true', 'false', 'yes', 'no', 'on', 'off'):
                on = v if isinstance(v, bool) else str(v).lower() in ('true', 'yes', 'on')
                if on and len(known[name]['choices']) > 1:
                    raise Refuse(f'"{name}" needs one of: {", ".join(known[name]["choices"])}.')
                pick = has[0] if on and has else 'Off'
            else:
                if str(v) not in known[name]['choices']:
                    raise Refuse(f'"{name}" cannot be "{v}". It takes one of: {", ".join(known[name]["choices"])}.')
                pick = str(v) if str(v) in has else 'Off'
            a[NameObject('/AS')] = NameObject('/' + pick)
            if pick != 'Off' or str(home.get('/V', '/Off'))[1:] not in known[name]['choices'] or len(known[name]['choices']) < 2:
                home[NameObject('/V')] = NameObject('/' + pick)
            continue
        v = str(v)
        if kind == 'choice' and known[name]['choices'] and v not in known[name]['choices'] and not int(s.get('/Ff') or 0) & 1 << 18:
            raise Refuse(f'"{name}" takes one of: {", ".join(known[name]["choices"])}.')
        if value(a, v):
            w.update_page_form_field_values(page, {name: v}, auto_regenerate=False)
        else:
            home[NameObject('/V')] = TextStringObject(v)
            box = [float(x) for x in a['/Rect']]
            at = [o.get_object() is a for o in page['/Annots'].get_object()].index(True)
            draw.append({'page': n + 1, 'at': at, 'wide': abs(box[2] - box[0]), 'high': abs(box[3] - box[1]), 'text': v, 'lines': bool(int(s.get('/Ff') or 0) & 1 << 12)})
    return {**save(w), 'draw': draw}


def dress():
    """The pages of over.pdf become what places of a form show. Each place keeps its value and can be filled in again."""
    from pypdf.generic import ArrayObject, DictionaryObject, FloatObject, NameObject, StreamObject
    w = writer(reader(job['file']))
    over = reader('over.pdf')
    mend(over.pages, w)
    for x, top in zip(job['draw'], over.pages):
        a = w.pages[x['page'] - 1]['/Annots'].get_object()[x['at']].get_object()
        wide, high = float(top.mediabox.width), float(top.mediabox.height)
        look, back = a.get('/MK') or {}, b''
        for key, paint in (('/BG', 'rg 0 0 {w} {h} re f'), ('/BC', 'RG 1 w 0.5 0.5 {iw} {ih} re S')):
            c = [float(v) for v in look.get(key) or []]
            if c:
                c = c * 3 if len(c) == 1 else c if len(c) == 3 else [(1 - v) * (1 - c[3]) for v in c[:3]]
                back += ('q ' + ' '.join(f'{v:.3f}' for v in c) + ' ' + paint.format(w=wide, h=high, iw=wide - 1, ih=high - 1) + ' Q\n').encode()
        face = StreamObject()
        face.set_data(back + b'/Tx BMC q\n' + top.get_contents().get_data() + b'\nQ EMC')
        face.update({NameObject('/Type'): NameObject('/XObject'), NameObject('/Subtype'): NameObject('/Form'), NameObject('/BBox'): ArrayObject([FloatObject(v) for v in (0, 0, wide, high)]),
                     NameObject('/Resources'): top['/Resources'].clone(w)})
        a[NameObject('/AP')] = DictionaryObject({NameObject('/N'): w._add_object(face)})
    f = w._root_object.get('/AcroForm')
    if f is not None and '/NeedAppearances' in f.get_object():
        del f.get_object()['/NeedAppearances']
    return save(w)


def lighter(x):
    """A photo takes far less room as JPEG. Drawings with few colours do not, and stay exact."""
    from pypdf.generic import NameObject, StreamObject
    data, tint = x._data, x.get('/ColorSpace')
    rgb = tint == '/DeviceRGB' or isinstance(tint, list) and len(tint) == 2 and tint[0] == '/ICCBased' and tint[1].get_object().get('/N') == 3
    if x.get('/Filter') != '/FlateDecode' or not rgb or x.get('/BitsPerComponent') != 8 or '/DecodeParms' in x or len(data) < 60000:
        return x
    from PIL import Image
    b = io.BytesIO()
    Image.frombytes('RGB', (x['/Width'], x['/Height']), x.get_data()).save(b, 'JPEG', quality=88, subsampling=0)
    if b.tell() * 2 > len(data):
        return x
    new = StreamObject()
    new.update({k: v for k, v in x.items() if k not in ('/Filter', '/Length')})
    new[NameObject('/Filter')] = NameObject('/DCTDecode')
    new._data = b.getvalue()
    return new


def mend(pages, w):
    """Joined Kurdish letters that no character stands for were written with stand-ins. Who copies or searches the page gets the letters."""
    from pypdf.generic import NameObject, StreamObject
    letters, seen = open('letters.txt', encoding='utf-8').read().split('\n'), set()
    done = {}

    def letter(m):
        n = int(m[2], 16) - 0xE000
        return m[1] + (letters[n // 2].encode('utf-16-be').hex().upper() if n % 2 == 0 and n // 2 < len(letters) else m[2]) + '>'

    def go(r):
        r = (r or {}).get_object() if hasattr(r, 'get_object') else r or {}
        for f in (r.get('/Font') or {}).values():
            f = f.get_object()
            if '/ToUnicode' in f and id(f) not in seen:
                seen.add(id(f))
                new = StreamObject()
                new.set_data(re.sub(r'(>\s*<)(E[0-7][0-9A-Fa-f]{2})>', letter, f['/ToUnicode'].get_object().get_data().decode('latin-1')).encode('latin-1'))
                f[NameObject('/ToUnicode')] = w._add_object(new)
        shots = r.get('/XObject') or {}
        for k in shots:
            x = shots[k].get_object()
            if x.get('/Subtype') == '/Image':
                if id(x) not in done:
                    new = lighter(x)
                    done[id(x)] = x, None if new is x else w._add_object(new)
                if done[id(x)][1] is not None:
                    shots[k] = done[id(x)][1]
            elif '/Resources' in x and id(x) not in seen:
                seen.add(id(x))
                go(x['/Resources'])
    for p in pages:
        go(p.get('/Resources'))


def finish():
    """What the app has printed becomes a proper file: with its title, and with words that can be found in it."""
    w = writer(reader(job['file']))
    mend(w.pages, w)
    if job.get('links'):
        from pypdf.annotations import Link
        for x in job['links']:
            high = float(w.pages[x['page']].mediabox.height)
            w.add_annotation(x['page'], Link(rect=(x['left'], high - x['bottom'], x['right'], high - x['top']), url=x['url']))
    if job.get('title'):
        w.add_metadata({'/Title': job['title'][:200]})
    return save(w)


def stamp():
    """Lays the pages of over.pdf over, or under, the pages they belong to. Each was drawn for that page as it is seen."""
    import pypdf
    w = writer(reader(job['file']))
    over = reader('over.pdf')
    mend(over.pages, w)
    for n, top in zip(job['pages'], over.pages):
        page = w.pages[n - 1]
        c, turn = page.cropbox, page.rotation % 360
        wide, high = float(c.width), float(c.height)
        sw, sh = (high, wide) if turn in (90, 270) else (wide, high)
        t = pypdf.Transformation().scale(sw / float(top.mediabox.width), sh / float(top.mediabox.height))
        t = {0: lambda t: t, 90: lambda t: t.rotate(90).translate(wide, 0), 180: lambda t: t.rotate(180).translate(wide, high), 270: lambda t: t.rotate(270).translate(0, high)}[turn](t)
        page.merge_transformed_page(top, t.translate(float(c.left), float(c.bottom)), over=not job.get('under'))
        page.compress_content_streams()
    return save(w)


def flat():
    """What stands in the places of a form, and notes and stamps, as a part of the pages: Android draws only those. Just for looking at."""
    from pypdf.generic import ArrayObject, DictionaryObject, NameObject
    w = writer(reader(job['file']))
    for n, page, a, name, s in list(walk(w)):
        v = s.get('/V')
        if '/AP' not in a and s.get('/FT') in ('/Tx', '/Ch') and isinstance(v, str) and v and value(a, v):
            try:
                w.update_page_form_field_values(page, {name: v}, auto_regenerate=False)
            except Exception:
                pass
    drawn = 0
    for page in w.pages:
        left, over = ArrayObject(), []
        for ref in page.get('/Annots') or []:
            a = ref.get_object()
            face = (a.get('/AP') or {}).get('/N')
            face = face.get_object() if face is not None else None
            if face is not None and not hasattr(face, 'get_data'):
                face = face.get(a.get('/AS', '/Off'))
                face = face.get_object() if face is not None else None
            if face is None or a.get('/Subtype') in ('/Link', '/Popup') or int(a.get('/F') or 0) & 0x22:
                left.append(ref)
                continue
            try:
                x0, y0, x1, y1 = (float(v) for v in face.get('/BBox', [0, 0, 1, 1]))
                m = [float(v) for v in face.get('/Matrix', [1, 0, 0, 1, 0, 0])]
                xs, ys = zip(*((m[0] * x + m[2] * y + m[4], m[1] * x + m[3] * y + m[5]) for x in (x0, x1) for y in (y0, y1)))
                r = [float(v) for v in a['/Rect']]
                l, b, wide, high = min(r[0], r[2]), min(r[1], r[3]), abs(r[2] - r[0]), abs(r[3] - r[1])
                sx, sy = (wide / (max(xs) - min(xs)) if max(xs) > min(xs) else 1), (high / (max(ys) - min(ys)) if max(ys) > min(ys) else 1)
            except Exception:
                left.append(ref)
                continue
            face.update({NameObject('/Type'): NameObject('/XObject'), NameObject('/Subtype'): NameObject('/Form')})
            over.append((face, (sx, 0, 0, sy, l - min(xs) * sx, b - min(ys) * sy)))
        if not over:
            continue
        own = DictionaryObject((page.get('/Resources') or DictionaryObject()).get_object())
        shots = DictionaryObject((own.get('/XObject') or DictionaryObject()).get_object())
        code = []
        for i, (face, at) in enumerate(over):
            ref = face.indirect_reference or w._add_object(face)
            shots[NameObject(f'/AlfaFace{i}')] = ref
            code.append('q ' + ' '.join(f'{v:.5f}' for v in at) + f' cm /AlfaFace{i} Do Q')
        own[NameObject('/XObject')] = shots
        page[NameObject('/Resources')] = own
        # What the page itself does to its state must not reach what comes after it.
        c = page.get_contents()
        from pypdf.generic import StreamObject
        new = StreamObject()
        new.set_data(b'q\n' + (c.get_data() if c is not None else b'') + b'\nQ\n' + '\n'.join(code).encode())
        page[NameObject('/Contents')] = w._add_object(new)
        page[NameObject('/Annots')] = left
        drawn += len(over)
    return {**(save(w) if drawn else {'pages': len(w.pages)}), 'drawn': drawn}


answer(read_pdf=read_pdf, flat=flat, arrange=arrange, fill=fill, dress=dress, stamp=stamp, finish=finish)
