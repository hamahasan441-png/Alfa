// Goes in front of a page that is being tried out. It notes what goes wrong, lets steps be
// taken as a person would take them, and tells the app. The page has no network.
(() => {
  const notes = []
  let room = 20_000
  const show = (x) => { try { return typeof x === 'string' ? x : x instanceof Error ? `${x.name}: ${x.message}` : x instanceof Element ? `<${x.tagName.toLowerCase()}>` : JSON.stringify(x) ?? String(x) } catch { return String(x) } }
  const at = (file, line) => file ? ` (${String(file).replace(location.origin + '/', '')}${line ? ':' + line : ''})` : ''
  const note = (kind, text) => { text = String(text).slice(0, 2000); if ((room -= text.length) > 0) notes.push(`${kind}: ${text}`) }
  let bad = 0
  const wrong = (text) => { bad++; note('error', text) }
  for (const k of ['log', 'info', 'warn', 'debug']) console[k] = (...a) => note(k, a.map(show).join(' '))
  console.error = (...a) => wrong(a.map(show).join(' '))
  const inner = (x) => x?.stack?.split('\n').map((l) => l.match(/(https:\/\/[^)\s]+?):(\d+):\d+/)).find(Boolean)
  addEventListener('error', (e) => {
    if (e.target instanceof Element) return wrong(`${show(e.target)} could not load ${e.target.getAttribute('src') ?? e.target.getAttribute('href')}. The page may use only files of the project.`)
    wrong(e.message + at(e.filename, e.lineno))
  }, true)
  addEventListener('unhandledrejection', (e) => { const i = inner(e.reason); wrong('Uncaught (in promise) ' + show(e.reason) + (i ? at(i[1], i[2]) : '')) })
  addEventListener('securitypolicyviolation', (e) => wrong(`Blocked: ${e.blockedURI}. There is no network, and the page may use only files of the project.`))
  window.alert = (m) => note('alert', m)
  window.confirm = (m) => { note('confirm, answered yes', m); return true }
  window.prompt = (m, d = '') => { note('prompt, answered ' + show(d), m); return d }
  window.open = (u) => { note('wanted to open', u); return null }
  // Nobody looks at the page, so the phone would not draw frames for it.
  window.requestAnimationFrame = (f) => setTimeout(() => f(performance.now()), 16)
  window.cancelAnimationFrame = (n) => clearTimeout(n)
  const store = () => { const m = new Map(); return new Proxy({}, {
    get: (_, k) => ({ getItem: (n) => m.get(String(n)) ?? null, setItem: (n, v) => { m.set(String(n), String(v)) }, removeItem: (n) => { m.delete(String(n)) }, clear: () => m.clear(), key: (i) => [...m.keys()][i] ?? null, length: m.size })[k] ?? m.get(k),
    set: (_, k, v) => { m.set(k, String(v)); return true }, deleteProperty: (_, k) => { m.delete(k); return true }, ownKeys: () => [...m.keys()], getOwnPropertyDescriptor: (_, k) => m.has(k) ? { value: m.get(k), enumerable: true, configurable: true } : undefined,
  }) }
  for (const k of ['localStorage', 'sessionStorage']) { const s = store(); Object.defineProperty(window, k, { get: () => s, configurable: true }) }

  const sleep = (ms) => new Promise((r) => setTimeout(r, ms))
  const one = (s) => { if (s instanceof Element) return s; const e = document.querySelector(s); if (!e) throw new Error(`Nothing on the page matches ${s}`); return e }
  const tools = {
    $: (s) => document.querySelector(s), $$: (s) => [...document.querySelectorAll(s)], wait: sleep,
    text: (s) => one(s).innerText.trim(),
    click: async (s) => { const e = one(s); if (e.disabled) throw new Error(`${s} is disabled`); e.focus?.(); for (const k of ['pointerdown', 'mousedown', 'pointerup', 'mouseup']) e.dispatchEvent(new (k[0] === 'p' ? PointerEvent : MouseEvent)(k, { bubbles: true, cancelable: true })); e.click(); await sleep(30) },
    type: async (s, v) => { const e = one(s); e.focus?.(); const p = e instanceof HTMLTextAreaElement ? HTMLTextAreaElement : e instanceof HTMLSelectElement ? HTMLSelectElement : HTMLInputElement; Object.getOwnPropertyDescriptor(p.prototype, 'value').set.call(e, v); e.dispatchEvent(new InputEvent('input', { bubbles: true, data: v })); e.dispatchEvent(new Event('change', { bubbles: true })); await sleep(30) },
    press: async (key, s) => { const e = s ? one(s) : document.activeElement ?? document.body; for (const k of ['keydown', 'keyup']) e.dispatchEvent(new KeyboardEvent(k, { key, code: key, bubbles: true, cancelable: true })); await sleep(30) },
  }
  addEventListener('message', (first) => {
    const app = first.ports[0]
    if (!app) return
    app.onmessage = async (e) => {
      const job = JSON.parse(e.data)
      if (job.stop) return
      app.postMessage('{"started":true}')
      if (document.readyState !== 'complete') await new Promise((r) => addEventListener('load', r, { once: true }))
      await sleep(job.wait)
      let steps = ''
      if (job.code) {
        try { const r = await new (async () => {}).constructor(...Object.keys(tools), job.code)(...Object.values(tools)); steps = r === undefined ? 'The steps were taken.' : 'The steps gave: ' + show(r).slice(0, 8000) }
        catch (x) { bad++; steps = `The steps failed: ${show(x)}` }
        await sleep(300)
      }
      const words = (document.body?.innerText ?? '').trim().replace(/\n{3,}/g, '\n\n')
      const wide = document.documentElement.scrollWidth - innerWidth
      const out = [
        `Title: ${document.title || '(none)'}`, steps,
        notes.length ? 'What the page said:\n' + notes.join('\n') : 'No errors and no messages.',
        wide > 4 ? `The page is ${wide} pixels wider than the screen of ${innerWidth}.` : '',
        words ? `Words on the page:\n${words.slice(0, 4000)}${words.length > 4000 ? '…' : ''}` : 'There are no words on the page.',
      ].filter(Boolean).join('\n\n')
      app.postMessage(JSON.stringify({ out }))
      app.postMessage(JSON.stringify({ done: { code: bad ? 1 : 0, error: '', files: {}, gone: [], skipped: [], pictures: [], look: true } }))
    }
    app.postMessage('{"ready":true}')
  }, { once: true })
  document.currentScript?.remove()
})()
