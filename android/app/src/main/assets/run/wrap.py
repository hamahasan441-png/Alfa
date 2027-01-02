"""Runs one program the way `python file.py` would, on the copy of the project in /project."""
import hashlib, json, os, sys, types, traceback, pathlib

job = json.loads(job)
ROOT = pathlib.Path('/project')
ROOT.mkdir(exist_ok=True)
for name, text in job['files'].items():
    p = ROOT / name
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_bytes(text.encode())
# Files that are not text were put there before. They leave through the worker, and only if they changed.
papers = {name: hashlib.sha256((ROOT / name).read_bytes()).digest() for name in job.get('papers', {})}
os.chdir(ROOT)
code = job.get('code')
path = str(ROOT / job['path']) if job.get('path') else '/alfa/main.py'
if code is not None:
    pathlib.Path('/alfa').mkdir(exist_ok=True)
    pathlib.Path(path).write_text(code)
sys.argv = [job.get('path') or 'main.py', *job.get('args', [])]
sys.path.insert(0, str(ROOT) if code is not None else os.path.dirname(path))
if str(ROOT) not in sys.path:
    sys.path.insert(1, str(ROOT))
sys.dont_write_bytecode = True
import warnings
warnings.filterwarnings('ignore', message='FigureCanvasAgg is non-interactive')


async def run():
    import inspect, ast
    main = types.ModuleType('__main__')
    main.__file__ = path
    main.__builtins__ = __builtins__
    mine, sys.modules['__main__'] = sys.modules['__main__'], main
    try:
        made = compile(pathlib.Path(path).read_bytes(), path, 'exec', dont_inherit=True, flags=ast.PyCF_ALLOW_TOP_LEVEL_AWAIT)
        r = eval(made, main.__dict__)
        if inspect.iscoroutine(r):
            await r
        # What the program left running on the loop is waited for, as asyncio.run would have done.
        import asyncio
        while left := [t for t in asyncio.all_tasks() if t is not asyncio.current_task()]:
            for r in await asyncio.gather(*left, return_exceptions=True):
                if isinstance(r, BaseException):
                    raise r
        return 0
    except SystemExit as e:
        if e.code is None or isinstance(e.code, int):
            return e.code or 0
        print(e.code, file=sys.stderr)
        return 1
    except BaseException as e:
        # Only the program's own lines: what runs it is not the person's concern.
        def own(t):
            kept = [f for f in t.stack if f.filename != '/alfa/wrap.py' and '/_pyodide/' not in f.filename]
            t.stack = traceback.StackSummary.from_list(kept)
            for u in (t.__cause__, t.__context__, *(t.exceptions or [])):
                if u is not None:
                    own(u)
            return t
        text = ''.join(own(traceback.TracebackException.from_exception(e)).format())
        sys.stderr.write(text.replace('/alfa/main.py', 'main.py').replace('/project/', ''))
        return 1
    finally:
        for s in (sys.stdout, sys.stderr):
            try: s.flush()
            except Exception: pass
        sys.modules['__main__'] = mine


code = await run()
# What plt.show() would have put on a screen is kept as pictures.
shown = []
if 'matplotlib.pyplot' in sys.modules and not any(str(p.relative_to(ROOT)) not in papers for p in ROOT.rglob('*.png')):
    plt = sys.modules['matplotlib.pyplot']
    for n in plt.get_fignums()[:4]:
        try: plt.figure(n).savefig(ROOT / f'figure-{n}.png', dpi=130); shown.append(f'figure-{n}.png')
        except Exception as e: print(f'The figure could not be drawn: {e}', file=sys.stderr)
files, made, skipped, pictures, room, more = {}, [], [], [], 2_000_000, 24_000_000
KINDS = ('.pdf', '.docx', '.png', '.jpg', '.jpeg', '.gif', '.webp')
for p in sorted(ROOT.rglob('*')):
    name = str(p.relative_to(ROOT))
    if not p.is_file() or '__pycache__' in name:
        continue
    data = p.read_bytes()
    old = job['files'].get(name)
    if old is not None and data == old.encode() or name in papers and papers[name] == hashlib.sha256(data).digest():
        continue
    paper = p.suffix.lower() in KINDS
    try:
        if paper: raise ValueError
        text = data.decode()
        if '\0' in text or len(text) > room: raise ValueError
        room -= len(text)
        files[name] = text
    except ValueError:
        if paper and 0 < len(data) <= more:
            more -= len(data)
            made.append(name)
            if p.suffix.lower() in KINDS[2:] and len(pictures) < 4:
                pictures.append(name)
        else:
            skipped.append(name)
json.dumps({'code': code & 255, 'files': files, 'papers': made, 'gone': [n for n in (*job['files'], *papers) if not (ROOT / n).is_file()], 'skipped': skipped, 'pictures': pictures, 'shown': shown})
