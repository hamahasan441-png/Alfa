/**
 * forge — one bounded model question that wants JSON back (zero dependencies).
 *
 * Shared by the intent card and the critic. No tools, no history, one try.
 * Any failure — provider down, timeout, prose instead of JSON — is `null`:
 * both callers are additions to checks that already stand without them.
 */
import { chatOnce } from "./providers.js"

/** The first complete JSON object in a text, or null. */
export function jsonObjectIn(text) {
  const s = String(text ?? "")
  for (let at = s.indexOf("{"); at >= 0; at = s.indexOf("{", at + 1)) {
    let depth = 0, str = false
    for (let i = at; i < s.length; i++) {
      const c = s[i]
      if (str) { if (c === "\\") i++; else if (c === '"') str = false; continue }
      if (c === '"') str = true
      else if (c === "{") depth++
      else if (c === "}" && --depth === 0) {
        try { const v = JSON.parse(s.slice(at, i + 1)); if (v && typeof v === "object") return v } catch { /* try the next one */ }
        break
      }
    }
  }
  return null
}

export async function askForJson({ provider: p, model = null, system, content, maxTokens = 700, retry = null, signal = null, timeoutMs = 45000, ask = chatOnce }) {
  try {
    const r = await ask({
      protocol: p.protocol, baseUrl: p.baseUrl, apiKey: p.apiKey, model: model || p.model, providerName: p.name,
      system, messages: [{ role: "user", content }], maxTokens,
      connectMs: retry?.connectMs, requestTimeoutMs: Math.min(timeoutMs, retry?.requestTimeoutMs ?? timeoutMs), signal,
    })
    return { json: jsonObjectIn(r?.content), usage: r?.usage ?? null }
  } catch (e) {
    if (signal?.aborted) throw e
    return { json: null, usage: null, error: String(e?.message ?? e).slice(0, 160) }
  }
}

/** Is `quote` really in `source`? Whitespace and case aside, word for word. */
export function quotedIn(source, quote, min = 4) {
  const n = (x) => String(x ?? "").normalize("NFKC").replace(/\s+/g, " ").trim().toLowerCase()
  const q = n(quote)
  return q.length >= min && n(source).includes(q)
}
