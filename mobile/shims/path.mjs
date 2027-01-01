/** The part of node:path that Alfa's shared modules use, for an engine without
 *  Node. POSIX only. tests/test-mobile-engine.mjs compares it with the real one. */
const norm = (p, abs) => {
  const out = []
  for (const s of p.split("/")) {
    if (!s || s === ".") continue
    if (s === "..") { if (out.length && out.at(-1) !== "..") out.pop(); else if (!abs) out.push("..") } else out.push(s)
  }
  return out.join("/")
}
const isAbsolute = (p) => p.startsWith("/")
const normalize = (p) => { const abs = isAbsolute(p), n = norm(p, abs); return (abs ? "/" : "") + n + (n && /\/$/.test(p) ? "/" : "") || "." }
const join = (...a) => normalize(a.filter(Boolean).join("/") || ".")
const resolve = (...a) => { let r = ""; for (const p of ["/", ...a].reverse()) { if (!p) continue; r = r ? `${p}/${r}` : p; if (isAbsolute(p)) break } return "/" + norm(r, true) }
const basename = (p, ext = "") => { const b = p.replace(/\/+$/, "").split("/").pop() ?? ""; return ext && b !== ext && b.endsWith(ext) ? b.slice(0, -ext.length) : b }
const dirname = (p) => { const t = p.replace(/\/+$/, ""), i = t.lastIndexOf("/"); return i < 0 ? (p.startsWith("/") ? "/" : ".") : t.slice(0, i).replace(/\/+$/, "") || "/" }
const extname = (p) => { const b = basename(p), i = b.lastIndexOf("."); return i <= 0 ? "" : b.slice(i) }
const relative = (from, to) => {
  const a = resolve(from).split("/").filter(Boolean), b = resolve(to).split("/").filter(Boolean)
  let i = 0
  while (i < a.length && i < b.length && a[i] === b[i]) i++
  return [...a.slice(i).map(() => ".."), ...b.slice(i)].join("/")
}
const sep = "/"
export { basename, dirname, extname, isAbsolute, join, normalize, relative, resolve, sep }
export default { basename, dirname, extname, isAbsolute, join, normalize, relative, resolve, sep }
