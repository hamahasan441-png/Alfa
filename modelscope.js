/**
 * forge — "do not use an online model" (K19), kept for every model call
 *
 * requestlimits.js refuses TOOL calls the user ruled out. A model call is not
 * a tool call: the main loop, the intent card, the critic, the compaction
 * summary, a failover and a health probe each talk to a provider on their own.
 * One of them forgetting the rule sends the user's text out, so the rule is
 * checked where all of them meet — in providers.js, immediately before the
 * request leaves — and carried there by an async context rather than by an
 * argument every caller would have to pass on.
 *
 * The scope can only be tightened: a run inside a restricted run stays
 * restricted, whatever its own task text says.
 *
 * "Local" means this machine or a private address the user configured. A name
 * that must be looked up in public DNS is online. Ollama also serves models
 * that run on its own servers through localhost ("…-cloud", "…:cloud"); those
 * are online too, whatever the address says.
 */
import { loadBuiltin } from "./lazybuiltin.js"

let store = null // AsyncLocalStorage, created by the first restricted run

/** Run fn in a scope of its own; `reason` limits its model calls to local ones. */
export function withModelScope(reason, fn) {
  store ??= new (loadBuiltin("async_hooks").AsyncLocalStorage)()
  return store.run({ reason: store.getStore()?.reason ?? (reason ? String(reason) : null) }, fn)
}

/** Tighten the scope this code runs in (a limit read after the run started). */
export function restrictModelScope(reason) {
  const s = store?.getStore()
  if (s && reason) s.reason ??= String(reason)
}

/** The user's sentence that restricts this run to local models, or null. */
export const localModelsOnly = () => store?.getStore()?.reason ?? null

/** Why a run of `text` is limited to local models, or null. */
export function modelScopeReason(config, limits = []) {
  if (config?.agent?.localModels === true) return "agent.localModels is on"
  return (typeof limits === "string" ? limits : limits?.find((l) => l.id === "local_model")?.phrase) ?? null
}

const V4_PRIVATE = /^(?:127\.|10\.|192\.168\.|172\.(?:1[6-9]|2\d|3[01])\.|169\.254\.|0\.0\.0\.0$)/

export function isLocalEndpoint(baseUrl) {
  let host
  try { host = new URL(String(baseUrl ?? "")).hostname.toLowerCase().replace(/^\[|\]$/g, "") } catch { return false }
  if (/^\d+(?:\.\d+){3}$/.test(host)) return V4_PRIVATE.test(host)
  if (host.includes(":")) return host === "::1" || /^f[cd][0-9a-f]{2}:|^fe[89ab][0-9a-f]:/.test(host)
  return host === "localhost" || /\.(?:localhost|local|internal|lan|home\.arpa)$/.test(host) || !host.includes(".")
}

export const isLocalModel = ({ baseUrl, model } = {}) => isLocalEndpoint(baseUrl) && !/[-:]cloud$/i.test(String(model ?? ""))

/** The refusal for this call, or null when it may go out. */
export function onlineModelRefusal(target = {}) {
  const reason = localModelsOnly()
  if (!reason || isLocalModel(target)) return null
  return `the request says not to use an online model ("${reason}") and ${target.providerName ? `"${target.providerName}"` : "this provider"} is online — nothing was sent. Configure a model on this device (for example Ollama or llama.cpp on localhost) or lift that limit.`
}
