// The small part of Node that scripts and tests in a project use most, over the copy of its files.

export class Exit extends Error { constructor(code) { super('exit'); this.code = code } }

const plain = (o) => { const p = Object.getPrototypeOf(o); return p === Object.prototype || p === null }
export function inspect(x, depth = 2, seen = [], top = false) {
  if (typeof x === 'string') return top ? x : `'${x.replaceAll('\\', '\\\\').replaceAll('\n', '\\n').replaceAll("'", "\\'")}'`
  if (typeof x === 'bigint') return x + 'n'
  if (Object.is(x, -0)) return '-0'
  if (typeof x === 'function') return /^class\b/.test(Function.prototype.toString.call(x)) ? `[class ${x.name || '(anonymous)'}]` : `[Function${x.name ? ': ' + x.name : ' (anonymous)'}]`
  if (x === null || typeof x !== 'object') return String(x)
  if (x instanceof Error) return (x.stack && String(x.stack).includes(x.message) ? String(x.stack) : `${x.name}: ${x.message}`).split('\n').filter((l) => !/work\.js|node\.js/.test(l)).join('\n')
  if (x instanceof Date) return isNaN(x) ? 'Invalid Date' : x.toISOString()
  if (x instanceof RegExp) return String(x)
  if (x instanceof Promise) return 'Promise { … }'
  if (seen.includes(x)) return '[Circular]'
  const name = x.constructor?.name
  if (seen.length > depth) return Array.isArray(x) ? '[Array]' : `[${name || 'Object'}]`
  const go = (v) => inspect(v, depth, [...seen, x])
  const wrap = (head, open, items, close) => {
    if (!items.length) return head + open + close
    const one = head + open + (open === '[' ? ' ' : ' ') + items.join(', ') + ' ' + close
    return one.length <= 76 && !one.includes('\n') ? one : head + open + '\n' + items.map((i) => '  ' + i.replaceAll('\n', '\n  ')).join(',\n') + '\n' + close
  }
  const cut = (items) => items.length > 100 ? [...items.slice(0, 100), `… ${items.length - 100} more`] : items
  const pairs = () => Object.keys(x).map((k) => `${/^[A-Za-z_$][\w$]*$/.test(k) ? k : `'${k}'`}: ${Object.getOwnPropertyDescriptor(x, k)?.get ? '[Getter]' : go(x[k])}`)
  if (Array.isArray(x)) return wrap('', '[', cut(Array.from(x, go)), ']')
  if (ArrayBuffer.isView(x) && x.length !== undefined) return wrap(`${name}(${x.length}) `, '[', cut(Array.from(x, String)), ']')
  if (x instanceof Map) return wrap(`Map(${x.size}) `, '{', cut([...x].map(([k, v]) => `${go(k)} => ${go(v)}`)), '}')
  if (x instanceof Set) return wrap(`Set(${x.size}) `, '{', cut([...x].map(go)), '}')
  return wrap(plain(x) ? '' : (name || '[Object: null prototype]') + ' ', '{', cut(pairs()), '}')
}
export function format(...a) {
  let head = ''
  if (typeof a[0] === 'string' && a[0].includes('%') && a.length > 1) {
    const text = a.shift()
    head = text.replace(/%([sdifjoOc%])/g, (all, k) => {
      if (k === '%') return '%'
      if (!a.length) return all
      const v = a.shift()
      return k === 's' ? (typeof v === 'string' ? v : inspect(v, 0, [], true)) : k === 'd' ? String(typeof v === 'bigint' ? v + 'n' : Number(v)) : k === 'i' ? String(parseInt(v)) : k === 'f' ? String(parseFloat(v)) : k === 'j' ? JSON.stringify(v) : k === 'c' ? '' : inspect(v)
    })
    return [head, ...a.map((x) => inspect(x, 2, [], true))].join(' ')
  }
  return a.map((x) => inspect(x, 2, [], true)).join(' ')
}

function same(a, b, strict, seen = new Map()) {
  if (strict ? Object.is(a, b) : a == b || a !== a && b !== b) return true // eslint-disable-line eqeqeq
  if (typeof a !== 'object' || typeof b !== 'object' || !a || !b) return false
  if (strict && Object.getPrototypeOf(a) !== Object.getPrototypeOf(b)) return false
  if (seen.get(a) === b) return true
  seen.set(a, b)
  if (a instanceof Date && b instanceof Date) return a.getTime() === b.getTime()
  if (a instanceof RegExp && b instanceof RegExp) return String(a) === String(b)
  if (a instanceof Error && b instanceof Error && (a.message !== b.message || a.name !== b.name)) return false
  if (Array.isArray(a) !== Array.isArray(b)) return false
  if (a instanceof Map && b instanceof Map) return a.size === b.size && [...a].every(([k, v]) => b.has(k) && same(v, b.get(k), strict, seen))
  if (a instanceof Set && b instanceof Set) return a.size === b.size && [...a].every((v) => b.has(v) || [...b].some((w) => same(v, w, strict, seen)))
  const ka = Object.keys(a), kb = Object.keys(b)
  return ka.length === kb.length && ka.every((k) => Object.hasOwn(b, k) && same(a[k], b[k], strict, seen))
}

class AssertionError extends Error {
  constructor(o) { super(o.message); this.name = 'AssertionError'; this.code = 'ERR_ASSERTION'; this.actual = o.actual; this.expected = o.expected; this.operator = o.operator }
}
function asserts() {
  const fail = (m, actual, expected, operator, usual) => { if (m instanceof Error) throw m; throw new AssertionError({ message: m ?? usual, actual, expected, operator }) }
  const both = (a, b, what) => `${what}\n  actual:   ${inspect(a)}\n  expected: ${inspect(b)}`
  const ok = (v, m) => { if (!v) fail(m, v, true, '==', `The expression is not true: ${inspect(v)}`) }
  const fits = (x, want) => {
    if (want === undefined || typeof want === 'string') return true
    if (want instanceof RegExp) return want.test(String(x))
    if (typeof want === 'function') return want.prototype !== undefined && x instanceof want || !(want.prototype instanceof Error || want === Error) && want.call({}, x) === true
    return Object.keys(want).every((k) => want[k] instanceof RegExp && typeof x[k] === 'string' ? want[k].test(x[k]) : same(x[k], want[k], true))
  }
  const a = Object.assign((v, m) => ok(v, m), {
    ok, AssertionError,
    fail: (m = 'Failed') => fail(m, undefined, undefined, 'fail', 'Failed'),
    equal: (x, y, m) => { if (!(x == y || x !== x && y !== y)) fail(m, x, y, '==', both(x, y, 'The values are not equal:')) }, // eslint-disable-line eqeqeq
    notEqual: (x, y, m) => { if (x == y) fail(m, x, y, '!=', `Both are ${inspect(x)}`) }, // eslint-disable-line eqeqeq
    strictEqual: (x, y, m) => { if (!Object.is(x, y)) fail(m, x, y, 'strictEqual', both(x, y, 'The values are not equal:')) },
    notStrictEqual: (x, y, m) => { if (Object.is(x, y)) fail(m, x, y, 'notStrictEqual', `Both are ${inspect(x)}`) },
    deepEqual: (x, y, m) => { if (!same(x, y, false)) fail(m, x, y, 'deepEqual', both(x, y, 'The values are not deeply equal:')) },
    deepStrictEqual: (x, y, m) => { if (!same(x, y, true)) fail(m, x, y, 'deepStrictEqual', both(x, y, 'The values are not deeply equal:')) },
    notDeepEqual: (x, y, m) => { if (same(x, y, false)) fail(m, x, y, 'notDeepEqual', `Both are ${inspect(x)}`) },
    notDeepStrictEqual: (x, y, m) => { if (same(x, y, true)) fail(m, x, y, 'notDeepStrictEqual', `Both are ${inspect(x)}`) },
    match: (s, r, m) => { if (!r.test(s)) fail(m, s, r, 'match', `${inspect(s)} does not match ${r}`) },
    doesNotMatch: (s, r, m) => { if (r.test(s)) fail(m, s, r, 'doesNotMatch', `${inspect(s)} matches ${r}`) },
    throws: (f, want, m) => { let x, did = false; try { f() } catch (e) { did = true; x = e } if (!did) fail(typeof want === 'string' ? want : m, undefined, want, 'throws', 'Nothing was thrown.'); if (!fits(x, want)) throw x },
    doesNotThrow: (f) => { f() },
    rejects: async (p, want, m) => { let x, did = false; try { await (typeof p === 'function' ? p() : p) } catch (e) { did = true; x = e } if (!did) fail(typeof want === 'string' ? want : m, undefined, want, 'rejects', 'The promise was not rejected.'); if (!fits(x, want)) throw x },
    doesNotReject: async (p) => { await (typeof p === 'function' ? p() : p) },
    ifError: (x) => { if (x !== null && x !== undefined) throw x },
  })
  a.strict = Object.assign((v, m) => ok(v, m), a, { equal: a.strictEqual, notEqual: a.notStrictEqual, deepEqual: a.deepStrictEqual, notDeepEqual: a.notDeepStrictEqual })
  a.strict.strict = a.strict
  return a
}

const clean = (parts, root) => { const o = []; for (const p of parts) if (p === '..') { if (o.length && o.at(-1) !== '..') o.pop(); else if (!root) o.push('..') } else if (p && p !== '.') o.push(p); return o.join('/') }
const path = {
  sep: '/', delimiter: ':',
  normalize: (p) => { const root = p.startsWith('/'); return (root ? '/' : '') + clean(p.split('/'), root) || '.' },
  join: (...a) => path.normalize(a.filter(Boolean).join('/') || '.'),
  resolve: (...a) => { let r = ''; for (const p of ['/project', ...a]) r = p.startsWith('/') ? p : r + '/' + p; return path.normalize(r) },
  dirname: (p) => { const q = p.replace(/\/+$/, ''), i = q.lastIndexOf('/'); return i < 0 ? '.' : i === 0 ? '/' : q.slice(0, i) },
  basename: (p, end = '') => { const b = p.replace(/\/+$/, '').split('/').pop(); return end && b !== end && b.endsWith(end) ? b.slice(0, -end.length) : b },
  extname: (p) => { const b = path.basename(p), i = b.lastIndexOf('.'); return i <= 0 ? '' : b.slice(i) },
  isAbsolute: (p) => p.startsWith('/'),
  relative: (a, b) => { const x = path.resolve(a).split('/'), y = path.resolve(b).split('/'); let i = 0; while (i < x.length && x[i] === y[i]) i++; return [...x.slice(i).map(() => '..'), ...y.slice(i)].join('/') },
  parse: (p) => ({ root: p.startsWith('/') ? '/' : '', dir: path.dirname(p), base: path.basename(p), ext: path.extname(p), name: path.basename(p, path.extname(p)) }),
}
path.posix = path

class EventEmitter {
  #all = new Map()
  on(k, f) { this.#all.set(k, [...this.#all.get(k) ?? [], f]); return this }
  addListener(k, f) { return this.on(k, f) }
  once(k, f) { const g = (...a) => { this.off(k, g); f.apply(this, a) }; g.of = f; return this.on(k, g) }
  off(k, f) { this.#all.set(k, (this.#all.get(k) ?? []).filter((g) => g !== f && g.of !== f)); return this }
  removeListener(k, f) { return this.off(k, f) }
  removeAllListeners(k) { if (k === undefined) this.#all.clear(); else this.#all.delete(k); return this }
  emit(k, ...a) { const l = this.#all.get(k) ?? []; if (!l.length && k === 'error') throw a[0]; l.forEach((f) => f.apply(this, a)); return l.length > 0 }
  listenerCount(k) { return (this.#all.get(k) ?? []).length }
}
EventEmitter.EventEmitter = EventEmitter

export function modules({ files, input, args, main, out, stop, track }) {
  const at = (p) => { if (p instanceof URL) p = p.pathname; const r = path.relative('/project', String(p)); if (r.startsWith('..')) throw Object.assign(new Error(`EACCES: only the project's files can be reached, not '${p}'`), { code: 'EACCES' }); return r }
  const none = (what, p) => Object.assign(new Error(`ENOENT: no such file or directory, ${what} '${p}'`), { code: 'ENOENT', path: String(p) })
  const folders = new Set()
  const isFolder = (p) => p === '' || folders.has(p) || [...files.keys()].some((f) => f.startsWith(p + '/'))
  const text = (o) => typeof o === 'string' ? o : o?.encoding
  const body = (d) => typeof d === 'string' ? d : ArrayBuffer.isView(d) ? new TextDecoder().decode(d) : String(d)
  const fs = {
    readFileSync: (p, o) => { const t = p === 0 || p === '/dev/stdin' ? input : files.get(at(p)); if (t === undefined) throw none('open', p); return text(o) ? t : Object.assign(new TextEncoder().encode(t), { toString: () => t }) },
    writeFileSync: (p, d) => { const f = at(p); if (!f || isFolder(f)) throw Object.assign(new Error(`EISDIR: illegal operation on a directory, open '${p}'`), { code: 'EISDIR' }); const up = path.dirname(f); if (up !== '.' && !isFolder(up)) throw none('open', p); files.set(f, body(d)) },
    appendFileSync: (p, d) => fs.writeFileSync(p, (files.get(at(p)) ?? '') + body(d)),
    existsSync: (p) => { try { const f = at(p); return files.has(f) || isFolder(f) } catch { return false } },
    readdirSync: (p, o) => { const d = at(p); if (!isFolder(d)) throw none('scandir', p); const all = new Set([...files.keys(), ...folders].filter((f) => !d || f.startsWith(d + '/')).map((f) => f.slice(d ? d.length + 1 : 0)).map((f) => o?.recursive ? f : f.split('/')[0]).filter(Boolean)); return [...all].sort().map((n) => o?.withFileTypes ? { name: n, ...fs.statSync(path.join('/project', d, n)) } : n) },
    mkdirSync: (p, o) => { const d = at(p), up = path.dirname(d); if (up !== '.' && !isFolder(up) && !o?.recursive) throw none('mkdir', p); d.split('/').forEach((_, i, a) => folders.add(a.slice(0, i + 1).join('/'))) },
    unlinkSync: (p) => { if (!files.delete(at(p))) throw none('unlink', p) },
    rmSync: (p, o) => { const f = at(p); let n = files.delete(f) ? 1 : 0; if (o?.recursive) for (const k of [...files.keys()]) if (k.startsWith(f + '/')) { files.delete(k); n++ } if (folders.delete(f)) n++; if (!n && !o?.force) throw none('rm', p) },
    renameSync: (a, b) => { const t = files.get(at(a)); if (t === undefined) throw none('rename', a); files.set(at(b), t); files.delete(at(a)) },
    copyFileSync: (a, b) => { const t = files.get(at(a)); if (t === undefined) throw none('copyfile', a); fs.writeFileSync(b, t) },
    statSync: (p, o) => { const f = at(p), file = files.has(f); if (!file && !isFolder(f)) { if (o?.throwIfNoEntry === false) return undefined; throw none('stat', p) } return { size: file ? new TextEncoder().encode(files.get(f)).length : 0, isFile: () => file, isDirectory: () => !file, isSymbolicLink: () => false } },
  }
  fs.lstatSync = fs.statSync
  fs.accessSync = (p) => { if (!fs.existsSync(p)) throw none('access', p) }
  fs.promises = Object.fromEntries(Object.entries(fs).filter(([k]) => k.endsWith('Sync')).map(([k, f]) => [k.slice(0, -4), async (...a) => f(...a)]))
  for (const [k, f] of Object.entries(fs.promises)) if (k !== 'exists') fs[k] = (...a) => { const back = a.pop(); track(f(...a)).then((v) => back(null, v), back) }

  const process = Object.assign(new EventEmitter(), {
    argv: ['node', '/project/' + main, ...args], env: {}, platform: 'android', version: 'v0', versions: {}, pid: 1, exitCode: undefined, execArgv: [],
    cwd: () => '/project', exit: (code) => { const e = new Exit(Number(code ?? process.exitCode ?? 0)); stop(e); throw e },
    stdout: { write: (s) => { out(s); return true }, isTTY: false, columns: 80 }, stderr: { write: (s) => { out(s); return true }, isTTY: false },
    nextTick: (f, ...a) => queueMicrotask(() => f(...a)), uptime: () => performance.now() / 1000, memoryUsage: () => ({}),
    hrtime: Object.assign(() => { const t = performance.now(); return [Math.floor(t / 1000), Math.round(t % 1000 * 1e6)] }, { bigint: () => BigInt(Math.round(performance.now() * 1e6)) }),
  })
  process.stdin = Object.assign(new EventEmitter(), { isTTY: false, fd: 0, setEncoding() { return this }, resume() { return this }, async *[Symbol.asyncIterator]() { if (input) yield input } })
  const on = process.stdin.on.bind(process.stdin)
  process.stdin.on = (k, f) => { on(k, f); if (k === 'end') { const t = track(Promise.resolve()); t.then(() => { if (input) process.stdin.emit('data', input); process.stdin.emit('end') }) } return process.stdin }

  // node:test, with the same words in its report.
  const queue = []
  let failed = 0, passed = 0, skipped = 0, ran = false
  let group = { name: '', list: queue, hooks: { before: [], after: [], beforeEach: [], afterEach: [] } }
  const entry = (o, f) => (typeof o === 'function' ? [{}, o] : [o ?? {}, f])
  const test = (name, o, f) => { if (typeof name === 'function') [name, f] = [name.name || 'test', name]; const [opts, body] = entry(o, f); ran = true; group.list.push({ name, body, skip: opts.skip || !body, hooks: group.hooks, up: group }); return Promise.resolve() }
  const describe = (name, o, f) => { const [opts, body] = entry(o, f); ran = true; const up = group; const g = { name, list: [], hooks: { before: [], after: [], beforeEach: [], afterEach: [] }, up, skip: opts.skip }; up.list.push(g); group = g; try { body?.() } finally { group = up } }
  const hook = (k) => (f) => { group.hooks[k].push(f) }
  test.skip = (name) => test(name, { skip: true }, () => {}); test.todo = test.skip; test.only = test
  describe.skip = (name) => describe(name, { skip: true }, () => {}); describe.only = describe
  Object.assign(test, { test, it: test, describe, suite: describe, before: hook('before'), after: hook('after'), beforeEach: hook('beforeEach'), afterEach: hook('afterEach') })
  async function work(list, hooks, deep) {
    const pad = '  '.repeat(deep)
    for (const f of hooks.before) await f()
    for (let t = list.shift(); t; t = list.shift()) {
      if (t.skip) { skipped++; out(`${pad}﹣ ${t.name} # SKIP\n`); continue }
      if (t.list) { out(`${pad}▶ ${t.name}\n`); await work(t.list, t.hooks, deep + 1); continue }
      const chain = []; for (let g = t.up; g; g = g.up) chain.unshift(g.hooks)
      try {
        for (const h of chain) for (const f of h.beforeEach) await f()
        const inner = []
        await t.body({ name: t.name, test: async (n, o, f) => { const [, b] = entry(o, f); try { await b({ name: n }); inner.push(`${pad}  ✔ ${n}\n`); passed++ } catch (x) { inner.push(`${pad}  ✖ ${n}\n`); throw x } }, diagnostic: (s) => out(pad + 'ℹ ' + s + '\n'), skip: () => {}, mock: {} })
        for (const h of chain.reverse()) for (const f of h.afterEach) await f()
        passed++; out(`${pad}✔ ${t.name}\n${inner.join('')}`)
      } catch (x) {
        if (x instanceof Exit) throw x
        failed++; out(`${pad}✖ ${t.name}\n${(x instanceof AssertionError ? 'AssertionError: ' + x.message : inspect(x)).replace(/^/gm, pad + '  ')}\n`)
      }
    }
    for (const f of hooks.after) await f()
  }
  const tests = async () => { if (!queue.length) return; await track(work(queue, group.hooks, 0)) }

  const assert = asserts()
  const util = { inspect: (x, o) => inspect(x, o?.depth === null ? 99 : o?.depth ?? 2), format, isDeepStrictEqual: (a, b) => same(a, b, true), promisify: (f) => (...a) => new Promise((yes, no) => f(...a, (e, v) => e ? no(e) : yes(v))), types: {}, TextEncoder, TextDecoder }
  const readline = { createInterface: () => { const r = new EventEmitter(); const lines = input.replace(/\n$/, '').split('\n'); let at = 0; const on = r.on.bind(r); return Object.assign(r, { on: (k, f) => { on(k, f); if (k === 'line') track(Promise.resolve()).then(() => { while (at < lines.length && (input || at)) r.emit('line', lines[at++]); r.emit('close') }); return r }, question: (q, o, f) => { out(q); const a = lines[at++] ?? ''; const back = f ?? (typeof o === 'function' ? o : null); if (back) queueMicrotask(() => back(a)); else return Promise.resolve(a) }, close: () => r.emit('close'), setPrompt() {}, prompt() {}, async *[Symbol.asyncIterator]() { if (input) while (at < lines.length) yield lines[at++] } }) } }
  const os = { EOL: '\n', platform: () => 'android', tmpdir: () => '/project', cpus: () => [], homedir: () => '/project' }
  const wait = { setTimeout: (ms, v) => new Promise((r) => setTimeout(r, ms, v)), setImmediate: (v) => new Promise((r) => setTimeout(r, 0, v)) }
  const url = { URL, URLSearchParams, fileURLToPath: (u) => { const s = String(u); return s.startsWith('file:') ? new URL(s).pathname : '/project/' + main }, pathToFileURL: (p) => new URL('file://' + path.resolve(p)) }
  return {
    process, path, tests,
    get report() { return ran ? { passed, failed, skipped } : null },
    out,
    builtin: { assert, 'assert/strict': assert.strict, fs, 'fs/promises': fs.promises, path, 'path/posix': path, test, events: EventEmitter, util, readline, 'readline/promises': readline, os, process, url, 'timers/promises': wait, timers: { setTimeout: (...a) => setTimeout(...a), clearTimeout: (t) => clearTimeout(t) }, perf_hooks: { performance } },
  }
}

/** The exit code of a program that came to its own end. */
export function settle(node) {
  const r = node.report
  if (r) node.out(`\ntests ${r.passed + r.failed + r.skipped}, pass ${r.passed}, fail ${r.failed}, skipped ${r.skipped}\n`)
  return Number(node.process.exitCode ?? (r?.failed ? 1 : 0))
}
