// Runs one program on a copy of the project's files, then reports what it printed, how it
// ended and which files it left. It has no network, no clock limit of its own (the app ends it)
// and no way to the app's storage.
const post = postMessage.bind(self)
const clock = performance.now.bind(performance)
const real = { set: setTimeout.bind(self), clear: clearTimeout.bind(self) }

const MOST = 200_000, TAIL = 8_000
let sent = 0, tail = '', held = '', last = 0, lost = 0, first = 200
/** Output goes out in pieces while the program runs. Of an endless stream the start and the end are kept. */
function out(text) {
  text = String(text)
  const room = Math.max(0, MOST - sent)
  held += text.slice(0, room)
  sent += Math.min(room, text.length)
  const over = text.slice(room)
  if (over) { lost += over.length; tail = (tail + over).slice(-TAIL) }
  // The first lines go at once: a program that then hangs has still shown them.
  if (first-- > 0 || clock() - last > 120 || held.length > 20_000) flush()
}
function flush() { if (held) post({ out: held }); held = ''; last = clock() }

function finish(code, error, files = {}, gone = [], skipped = [], pictures = [], shown = []) {
  if (tail) held += (lost > tail.length ? `\n… ${lost - tail.length} characters left out …\n` : '') + tail
  tail = ''
  flush()
  post({ done: { code, error: error || '', files, gone, skipped, pictures, shown } })
}

onmessage = async (e) => {
  onmessage = null
  const job = e.data
  try { await (job.language === 'python' ? python(job) : javascript(job)) }
  catch (x) { finish(70, 'The runner failed: ' + (x?.message ?? x)) }
}

// ---- Python -----------------------------------------------------------------------

async function python(job) {
  const [{ loadPyodide }, lock, wrap] = await Promise.all([import('./py/pyodide.mjs'), fetch('./py/pyodide-lock.json').then((r) => r.text()), fetch('./wrap.py').then((r) => r.text())])
  const waiting = job.input ? job.input.split('\n') : []
  if (waiting.at(-1) === '') waiting.pop()
  const write = (d) => (bytes) => { out(d.decode(bytes, { stream: true })); return bytes.length }
  const py = await loadPyodide({ indexURL: new URL('./py/', location.href).href, lockFileContents: lock, packageBaseUrl: new URL('./py/', location.href).href, env: { MPLBACKEND: 'agg', PYTEST_ADDOPTS: '-p no:cacheprovider', HOME: '/project', PYTHONINSPECT: '', PYTHONDONTWRITEBYTECODE: '1' } })
  py.setStdin({ stdin: () => (waiting.length ? waiting.shift() : undefined) })
  py.setStdout({ write: write(new TextDecoder()), isatty: false })
  py.setStderr({ write: write(new TextDecoder()), isatty: false })
  // The libraries that came with the app and that this project asks for. One of the project's own files goes before them.
  const words = [job.code ?? '', ...Object.entries(job.files).filter(([p]) => p.endsWith('.py')).map(([, t]) => t)].join('\n')
  const asked = new Set([...words.matchAll(/^[ \t]*(?:from[ \t]+([\w.]+)[ \t]+import\b|import[ \t]+([\w., \t]+))/gm)].flatMap((m) => (m[1] ?? m[2]).split(',').map((w) => w.trim().split(/[.\s]/)[0])))
  const own = (n) => Object.keys(job.files).some((p) => p === n + '.py' || p.startsWith(n + '/'))
  const need = Object.values(JSON.parse(lock).packages).filter((p) => p.imports.some((i) => asked.has(i.split('.')[0]) && !own(i.split('.')[0]))).map((p) => p.name)
  if (need.length) await py.loadPackage(need, { messageCallback: () => {}, errorCallback: (m) => out(m + '\n') })
  // Files that are not text are fetched from the app one by one.
  for (const [path, at] of Object.entries(job.papers ?? {})) {
    const r = await fetch('./papers/' + at)
    if (!r.ok) throw new Error(`${path} could not be read`)
    py.FS.mkdirTree('/project/' + path.split('/').slice(0, -1).join('/'))
    py.FS.writeFile('/project/' + path, new Uint8Array(await r.arrayBuffer()))
  }
  post({ started: true })
  const space = py.toPy({ job: JSON.stringify(job) })
  const end = JSON.parse(await py.runPythonAsync(wrap, { globals: space, filename: '/alfa/wrap.py' }))
  for (const name of end.papers) {
    // In pieces, so that no message grows as large as a whole scan.
    const bytes = py.FS.readFile('/project/' + name)
    for (let at = 0; at < bytes.length; at += PIECE) post({ paper: { name, size: bytes.length, data: base64(bytes.subarray(at, at + PIECE)) } })
  }
  finish(end.code, '', end.files, end.gone, end.skipped, end.pictures, end.shown)
}
const PIECE = 1_500_000 // a multiple of three, so that the pieces join
function base64(bytes) {
  let text = ''
  for (let at = 0; at < bytes.length; at += 24_576) text += String.fromCharCode.apply(null, bytes.subarray(at, at + 24_576))
  return btoa(text)
}

// ---- JavaScript ---------------------------------------------------------------------

async function javascript(job) {
  const files = new Map(Object.entries(job.files))
  const first = new Map(files)
  const main = job.path || (job.code !== undefined ? job.language === 'typescript' ? 'main.ts' : 'main.js' : '')
  const { inspect, format, modules, Exit, settle } = await import('./node.js')
  /** TypeScript becomes JavaScript with every line where it was. Types are taken out, not judged. */
  const TS = /\.[mc]?ts$/
  let strip
  if (TS.test(main) || [...files.keys()].some((p) => TS.test(p))) {
    const module = { exports: {} }
    new Function('require', 'module', 'exports', await (await fetch('./ts/internal.js')).text())(
      (n) => n === 'util' ? { TextDecoder, TextEncoder } : { Buffer: { from: (t) => Uint8Array.from(atob(t), (c) => c.charCodeAt(0)) } }, module, module.exports)
    strip = (path, text) => {
      const go = (mode) => module.exports.transformSync(text, { mode, filename: path, deprecatedTsModuleAsError: false }).code
      try { return go('strip-only') } catch { try { return go('transform') } catch (x) { throw new SyntaxError(`${path}: ${x?.message ?? x?.snippet ?? x}${x?.startLine ? `\n    at ${path}:${x.startLine}\n    ${x.snippet ?? ''}` : ''}`) } }
    }
  }
  const made_js = new Map()
  /** A file's text as the engine takes it. */
  const code_of = (path) => {
    const text = path === main && job.code !== undefined ? job.code : files.get(path)
    if (text === undefined || !TS.test(path)) return text
    if (!made_js.has(path)) made_js.set(path, strip(path, text))
    return made_js.get(path)
  }
  const names = new Map() // blob address -> path, to make errors readable
  const clean = (s) => { for (const [url, path] of names) s = s.replaceAll(url, path); return s.split('\n').filter((l) => !/work\.js|node\.js|<anonymous>\)$/.test(l)).join('\n')
    // The first line of such a file follows the head that is put before it.
    .replace(/([^\s(]+):1:(\d+)/g, (all, path, n) => loaded.has(path) && !made.has(path) ? `${path}:1:${Math.max(1, n - 61)}` : all).replace(/Object\.eval \((.*)\)/g, '$1') }
  const tell = (x) => x instanceof Error || x?.stack ? clean(String(x.stack).startsWith(String(x.name)) || !x.message ? String(x.stack) : `${x.name}: ${x.message}\n${x.stack}`) : 'Uncaught ' + inspect(x)

  let stop
  const ended = new Promise((_, no) => { stop = no })
  ended.catch(() => {})
  const print = (...a) => { const s = format(...a) + '\n'; out(s.includes('blob:') ? clean(s) : s) }
  const counts = {}, times = {}
  let deep = 0
  const say = (...a) => print(...(deep ? [format(...a).replace(/^/gm, '  '.repeat(deep))] : a))
  self.console = {
    log: say, info: say, debug: say, warn: say, error: say, dir: (x) => say(x), trace: say,
    assert: (ok, ...a) => { if (!ok) say('Assertion failed' + (a.length ? ':' : ''), ...a) },
    table: (x) => say(x), group: (...a) => { if (a.length) say(...a); deep++ }, groupCollapsed: (...a) => { if (a.length) say(...a); deep++ }, groupEnd: () => { deep = Math.max(0, deep - 1) },
    count: (k = 'default') => say(`${k}: ${counts[k] = (counts[k] ?? 0) + 1}`), countReset: (k = 'default') => { counts[k] = 0 },
    time: (k = 'default') => { times[k] = clock() }, timeEnd: (k = 'default') => say(`${k}: ${(clock() - times[k]).toFixed(2)}ms`), timeLog: (k = 'default') => say(`${k}: ${(clock() - times[k]).toFixed(2)}ms`),
  }

  // A program is over when nothing it started is still waiting, as in Node.
  const pending = new Set()
  let quiet = () => {}
  const later = (f, ms, args, again) => {
    const id = real.set(function tick() {
      if (again) timers.set(id, real.set(tick, Math.max(1, ms))); else { pending.delete(id); timers.delete(id) }
      try { const r = typeof f === 'function' ? f(...args) : undefined; if (r?.then) r.then(undefined, stop) } catch (x) { stop(x) }
      if (!pending.size) quiet()
    }, ms)
    pending.add(id); timers.set(id, id)
    return Object.assign(Object.create({ unref() { pending.delete(id); if (!pending.size) quiet(); return this }, ref() { return this }, [Symbol.toPrimitive]: () => id }), { id })
  }
  const timers = new Map()
  const clear = (t) => { const id = t?.id ?? t; if (!timers.has(id)) return; real.clear(timers.get(id)); timers.delete(id); pending.delete(id); if (!pending.size) quiet() }
  self.setTimeout = (f, ms = 0, ...a) => later(f, ms, a, false)
  self.setInterval = (f, ms = 0, ...a) => later(f, ms, a, true)
  self.setImmediate = (f, ...a) => later(f, 0, a, false)
  self.clearTimeout = self.clearInterval = self.clearImmediate = clear
  addEventListener('unhandledrejection', (x) => { x.preventDefault(); stop(x.reason) })
  addEventListener('error', (x) => { x.preventDefault(); stop(x.error ?? new Error(x.message)) })

  const waiting = (job.input ?? '').split('\n')
  const node = modules({ files, input: job.input ?? '', args: job.args ?? [], main, out, stop, track: (p) => { const k = {}; pending.add(k); const done = () => { pending.delete(k); if (!pending.size) quiet() }; p.then(done, done); return p } })
  self.process = node.process
  self.global = self
  const Reader = self.Worker
  self.Buffer = undefined
  self.prompt = (q = '') => { if (q) out(q + '\n'); return waiting.length ? waiting.shift() : null }
  for (const name of ['postMessage', 'close', 'importScripts', 'XMLHttpRequest', 'WebSocket', 'EventSource', 'indexedDB', 'caches', 'BroadcastChannel', 'Worker'])
    try { Object.defineProperty(self, name, { value: undefined, configurable: true }) } catch { /* not in this WebView */ }
  self.fetch = async () => { throw new TypeError('There is no network here.') }

  const find = (from, name) => {
    const at = node.path.join(name.startsWith('/') ? '' : node.path.dirname(from), name).replace(/^\/?(project\/)?/, '')
    return [at, at + '.js', at + '.ts', at + '.mjs', at + '.cjs', at + '.mts', at + '.json', at + '/index.js', at + '/index.ts', at.replace(/js$/, 'ts')].find((p) => files.has(p))
  }
  const miss = (from, name) => Object.assign(new Error(`Cannot find module '${name}', asked for by ${from}.` + (/^[./]/.test(name) ? '' : ' Packages from npm are not available here; only project files and a few parts of Node are.')), { code: 'MODULE_NOT_FOUND' })
  const builtin = (name) => node.builtin[name.replace(/^node:/, '')]
  const HEAD = '(function (exports, require, module, __filename, __dirname) {'
  const wrapped = (text) => `${HEAD}${text.replace(/^#!.*/, '')}\n})`
  // As Node decides it: a file is a module when only a module may be written like that.
  const isModule = (path, text) => {
    if (/\.[mc][jt]s$/.test(path)) return /\.m.s$/.test(path)
    try { new Function(wrapped(text)); return false } catch (x) { return /\bimport\b|import\.meta|'export'|\bawait\b/.test(x.message) }
  }

  const loaded = new Map()
  function need(from, name) {
    const own = builtin(name)
    if (own) return own
    const path = /^[./]/.test(name) && find(from, name)
    if (!path) throw miss(from, name)
    if (loaded.has(path)) return loaded.get(path).exports
    const text = code_of(path)
    const module = { exports: {}, filename: path }
    loaded.set(path, module)
    if (path.endsWith('.json')) return module.exports = JSON.parse(text)
    if (isModule(path, text)) throw new Error(`${path} uses import and export, so it cannot be read with require. Use import instead.`)
    common(path, text, module)
    return module.exports
  }
  const common = (path, text, module) => (0, eval)(wrapped(text) + `\n//# sourceURL=${path}`).call(module.exports, module.exports, Object.assign((n) => need(path, n), { main: loaded.get(main) }), module, '/project/' + path, ('/project/' + node.path.dirname(path)).replace(/\/\.$/, ''))

  const made = new Map(), making = []
  const blob = (text, path) => { const url = URL.createObjectURL(new Blob([text], { type: 'text/javascript' })); names.set(url, path); return url }
  self.__alfa = { builtin, need }
  /** Each file becomes a module whose imports point at the other files. */
  function address(path, text = code_of(path)) {
    if (made.has(path)) return made.get(path)
    if (making.includes(path)) throw new Error(`${[...making.slice(making.indexOf(path)), path].join(' imports ')}. Modules that import each other in a circle cannot be run here.`)
    making.push(path)
    const code_before = (at) => text.slice(Math.max(0, at - 300), at)
    let code
    if (path.endsWith('.json')) code = 'export default ' + text
    else if (path !== main && !isModule(path, text)) code = names_of(`__alfa.need(${JSON.stringify(path)}, ${JSON.stringify('/' + path)})`, need(path, '/' + path))
    else code = text.replace(/^#!.*/, '').replace(/(\bfrom\s*|\bimport\s*\(\s*|\bimport\s*)(['"])([^'"\n]+)\2(\s*(?:with|assert)\s*\{[^}]*\})?/g, (all, lead, q, name, _, where) => {
      const own = builtin(name)
      if (own) return lead + q + address_of(name, own) + q
      const at = /^[./]/.test(name) && find(path, name)
      // Words that only look like an import, inside a text, stay as they are.
      if (!at) { if (/(?:^|[;\n])\s*(?:(?:import|export)\b[^;'"]*)?$/.test(code_before(where))) throw miss(path, name); return all }
      return lead + q + address(at) + q
    })
    making.pop()
    const url = blob(code, path)
    made.set(path, url)
    return url
  }
  const names_of = (expression, value) => `const it = ${expression}\nexport default it\n` + Object.keys(Object(value)).filter((k) => /^[A-Za-z_$][\w$]*$/.test(k) && k !== 'default' && !/^(?:delete|export|import|new|class|function|return|in|if|for|do|with|var|let|const|case|try|void|this|null|true|false|enum|super|throw|while|yield|switch|typeof|await|break|catch|debugger|else|extends|finally|instanceof|static|continue)$/.test(k)).map((k) => `const _${k} = it[${JSON.stringify(k)}]\nexport { _${k} as ${k} }`).join('\n')
  const address_of = (name, own) => { const k = 'node:' + name.replace(/^node:/, ''); if (!made.has(k)) made.set(k, blob(names_of(`__alfa.builtin(${JSON.stringify(name)})`, own), k)); return made.get(k) }

  /** The engine does not say where a program breaks the grammar. Only reading it, in a worker of its own, does. */
  async function place() {
    for (const [path, text] of [main, ...[...files.keys()].filter((p) => p !== main && (loaded.has(p) || made.has(p)))].map((p) => [p, code_of(p)])) {
      if (path.endsWith('.json') || text === undefined) continue
      // Without its imports and exports, line by line the same, a module reads like any other program.
      const body = !isModule(path, text) ? wrapped(text) : '(async function () {' + text.replace(/^([ \t]*)(?:import\b(?!\s*\()[^'"]*(['"])[^'"\n]*\2|export\s*(?:\{[^}]*\}|\*[^'"\n]*)(?:\s*from\s*['"][^'"\n]*['"])?)/gm, (all) => all.replace(/[^\n]/g, '')).replace(/^([ \t]*)export\s+default\b/gm, '$1void').replace(/^([ \t]*)export\b/gm, '$1').replaceAll('import.meta', '({})') + '\n})'
      const at = await new Promise((yes) => {
        const reader = new Reader(URL.createObjectURL(new Blob([body, ';postMessage(0)'], { type: 'text/javascript' })))
        reader.onmessage = () => { reader.terminate(); yes(0) }
        reader.onerror = (x) => { x.preventDefault(); reader.terminate(); yes(x.lineno || 0) }
      })
      if (at && at <= text.split('\n').length) return `    at ${path}:${at}\n    ${text.split('\n')[at - 1].trim().slice(0, 200)}\n`
    }
    return ''
  }

  post({ started: true })
  let code = 0, error = '', source
  try {
    source = code_of(main)
    if (source === undefined) throw miss('the app', main)
    const go = async () => {
      if (isModule(main, source)) await import(address(main, source))
      else { const module = { exports: {}, filename: main }; loaded.set(main, module); common(main, source, module) }
      // Promises settle first, then whatever still waits for a timer.
      for (let round = 0; round < 3; round++) { await new Promise((r) => real.set(r, 0)); await node.tests(); while (pending.size) { await new Promise((r) => { quiet = r }); await new Promise((r) => real.set(r, 0)) } }
    }
    await Promise.race([go(), ended])
    code = settle(node)
  } catch (x) {
    if (x instanceof Exit) code = x.code
    else { code = 1; out(tell(x).replace(/\s*$/, '\n') + (x instanceof SyntaxError && !/\n {4}at /.test(x.message) ? await place() : '')) }
  }
  const changed = {}, skipped = []
  for (const [p, t] of files) if (first.get(p) !== t) changed[p] = t
  finish(code, error, changed, [...first.keys()].filter((p) => !files.has(p)), skipped)
}
