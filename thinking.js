/**
 * How hard the model is asked to think: one level, in the shape each provider
 * accepts (zero dependencies, loaded on first use).
 *
 * Alfa had a boolean (`deep`) that became a fixed "high" for two model-name
 * patterns. A direct gpt-6.3-astra request carried no effort field at all, and
 * nothing above "high" could be asked for. Here a level is one of
 *
 *     low · medium · high · xhigh · max
 *
 * and thinkingFor() says what a given model really takes. A level the model
 * does not offer falls to the nearest one it does, and says so. A model that
 * has no such setting gets no field. `--deep` stays, and means "high".
 *
 * The table was checked against the providers' own pages on 2027-01-01:
 *   OpenAI      developers.openai.com/api/docs/guides/reasoning and the chat
 *               completions reference. `max` is a Responses API value; Chat
 *               Completions, which Alfa uses, goes up to `xhigh`. Reasoning
 *               models reject `max_tokens` and take `max_completion_tokens`.
 *   Anthropic   platform.claude.com/docs/en/build-with-claude/effort:
 *               `output_config.effort`; all five levels from 4.7 on, no xhigh
 *               on 4.6, up to high on Opus 4.5, none on other older models.
 *   OpenRouter  openrouter.ai/docs/guides/best-practices/reasoning-tokens:
 *               `reasoning.effort`; /models lists each model's efforts.
 * Add a model only after reading its page.
 */

export const THINKING_LEVELS = Object.freeze(["low", "medium", "high", "xhigh", "max"])
const UP_TO_HIGH = THINKING_LEVELS.slice(0, 3)
const UP_TO_XHIGH = THINKING_LEVELS.slice(0, 4)
const NO_XHIGH = ["low", "medium", "high", "max"]
/** What a hard task gets when nobody chose a level. */
export const DEFAULT_HARD_LEVEL = "high"

const SPOKEN = { deep: "high", med: "medium", mid: "medium", "extra-high": "xhigh", extrahigh: "xhigh", "x-high": "xhigh", maximum: "max", "کەم": "low", "ناوەند": "medium", "مامناوەند": "medium", "بەرز": "high", "زۆربەرز": "xhigh", "ئەوپەڕ": "max" }

/** A level as people write it → a level, "auto", or null when it is neither. */
export function parseLevel(value) {
  const s = String(value ?? "").normalize("NFKC").trim().toLowerCase()
  if (!s) return null
  if (s === "auto" || s === "خۆکار") return "auto"
  return THINKING_LEVELS.includes(s) ? s : SPOKEN[s] ?? null
}

const rank = (level) => THINKING_LEVELS.indexOf(level)
/** Does this level mean "think properly" — bigger answers, deep prompt rules? */
export const isDeepLevel = (level) => rank(level) >= rank("high")

/**
 * The level one run uses. A level the user chose (`--think`, `--deep`, or the
 * saved setting, in that order) is pinned: it decides, up or down. Otherwise
 * deep work gets "high" and everything else the provider's own default (no
 * field). The flags travel in FORGE_THINKING, so attempts and workers run as
 * the command that started them; one message's own choice in withThinking().
 */
export function resolveThinking({ config = {}, deep = false, level = null, env = process.env } = {}) {
  const chosen = parseLevel(level) ?? parseLevel(config?.agent?.thinkingNow) ?? parseLevel(env.FORGE_THINKING) ?? parseLevel(config?.agent?.thinking)
  if (chosen && chosen !== "auto") return { level: chosen, pinned: true }
  return { level: deep ? DEFAULT_HARD_LEVEL : null, pinned: false }
}

/** This config with one run's own level ("auto": none pinned). A copy, never saved. */
export function withThinking(config, level) {
  const l = parseLevel(level)
  return l ? { ...config, agent: { ...(config?.agent ?? {}), thinkingNow: l } } : config
}

/** One step up, or null at the top. From "provider's default" the next is high. */
export function nextLevel(level) {
  if (!level) return DEFAULT_HARD_LEVEL
  return THINKING_LEVELS[rank(level) + 1] ?? null
}

/** The closest level a model offers; between two equally close, the cheaper. */
export function nearestLevel(level, offered = []) {
  const at = rank(level)
  if (at < 0) return null
  return [...offered].filter((l) => rank(l) >= 0).sort((a, b) => Math.abs(rank(a) - at) - Math.abs(rank(b) - at) || rank(a) - rank(b))[0] ?? null
}

// ---- what each model offers --------------------------------------------------

/** OpenAI's own ids on Chat Completions. null: no effort setting. */
function openaiLevels(model) {
  const m = String(model ?? "").toLowerCase()
  if (/^o1-(mini|preview)/.test(m) || /-chat\b/.test(m)) return null
  if (/^o\d/.test(m)) return UP_TO_HIGH
  const v = /^gpt-(\d+)(?:\.(\d+))?/.exec(m)
  if (!v || Number(v[1]) < 5) return null
  if (Number(v[1]) === 5 && Number(v[2] ?? 0) < 2) return /codex-max/.test(m) ? UP_TO_XHIGH : UP_TO_HIGH
  return UP_TO_XHIGH
}

/** Anthropic ids. `budget: true` marks models that only take a thinking budget. */
function anthropicLevels(model) {
  const m = String(model ?? "").toLowerCase().replace(/^.*\//, "")
  if (/^claude-mythos-preview/.test(m)) return { levels: NO_XHIGH }
  const v = /^claude-(opus|sonnet|haiku|fable|mythos)-(\d+)(?:[-.](\d{1,2})(?!\d))?/.exec(m)
  if (!v) return { levels: null, budget: /^claude-/.test(m) }
  const major = Number(v[2]), minor = Number(v[3] ?? 0)
  if (major > 4 || (major === 4 && minor >= 7)) return { levels: THINKING_LEVELS }
  if (major === 4 && minor === 6) return { levels: NO_XHIGH }
  if (major === 4 && minor === 5 && v[1] === "opus") return { levels: UP_TO_HIGH }
  return { levels: null, budget: true }
}

// families OpenRouter serves that have no reasoning setting
const ROUTED_WITHOUT = /^(openai\/(gpt-[34]|chatgpt)|meta-llama\/|mistralai\/(mistral|mixtral|codestral|ministral|open-)|google\/gemma|cohere\/|anthropic\/claude-(2|3-haiku|3-opus|3-sonnet|3\.5|3-5)|openrouter\/)/i

/** `listed`: the model's own entry from OpenRouter's /models, when it is known. */
function openrouterLevels(model, listed) {
  if (listed && "reasoning" in listed && listed.reasoning !== undefined) {
    if (!listed.reasoning) return null
    const e = listed.reasoning.efforts
    if (Array.isArray(e)) return THINKING_LEVELS.filter((l) => e.includes(l))
    return e === null ? THINKING_LEVELS : UP_TO_HIGH
  }
  const m = String(model ?? "").toLowerCase().replace(/:.*$/, "")
  if (ROUTED_WITHOUT.test(m)) return null
  if (m.startsWith("openai/")) {
    const own = openaiLevels(m.slice(7))
    return /^openai\/gpt-([6-9]|\d\d)/.test(m) && own ? THINKING_LEVELS : own ?? UP_TO_HIGH
  }
  if (m.startsWith("anthropic/")) return anthropicLevels(m).levels ?? UP_TO_HIGH
  return UP_TO_HIGH
}

const routerKind = (protocol, baseUrl) => protocol === "anthropic" ? "anthropic" : /openrouter\.ai/i.test(baseUrl || "") ? "openrouter" : "openai"

/**
 * What to send for `level` on this model.
 * @returns {{ asked: string|null, applied: string|null, fields: object, offered: string[]|null, note: string }}
 *   `fields` are merged into the request body. `applied` null means the model
 *   has no such setting (`fields` is then empty). `note` is for the user.
 */
export function thinkingFor({ protocol = "openai", baseUrl = "", model = "", level = null, listed = null } = {}) {
  const none = { asked: level, applied: null, fields: {}, offered: null, note: "" }
  if (!level || rank(level) < 0) return { ...none, asked: null }
  const kind = routerKind(protocol, baseUrl)
  let offered = null, budget = false
  if (kind === "anthropic") { const a = anthropicLevels(model); offered = a.levels; budget = a.budget === true }
  else if (kind === "openrouter") offered = openrouterLevels(model, listed)
  else offered = openaiLevels(model)
  if (!offered?.length) {
    // an older Claude thinks with a token budget (providers.js sets it); it is
    // on or off, which is what "high" asked for
    if (budget && isDeepLevel(level)) return { ...none, applied: "high", offered: ["high"], note: level === "high" ? "" : `${model} has one thinking setting; using it instead of ${level}` }
    return { ...none, note: `${model || "this model"} has no thinking level; none is sent` }
  }
  const applied = nearestLevel(level, offered)
  const fields = kind === "anthropic" ? { output_config: { effort: applied } } : kind === "openrouter" ? { reasoning: { effort: applied } } : { reasoning_effort: applied }
  return { asked: level, applied, fields, offered: [...offered], note: applied === level ? "" : `${model} does not offer ${level} here; using ${applied}` }
}

/** Room for the thinking and the answer together. null: the caller's default. */
export function outputRoomFor(level) {
  return level === "xhigh" || level === "max" ? 32768 : level === "high" ? 16384 : null
}

/** How long one answer may take: the hardest two levels think for minutes. */
export function requestTimeFor(level, ms = 180000) {
  return level === "xhigh" || level === "max" ? Math.max(ms, 600000) : ms
}

/**
 * Does OpenAI itself serve this model with `max_completion_tokens` only?
 * Its reasoning models refuse `max_tokens`, so a deep run failed on its first
 * request. Other servers that speak the protocol keep the field they know.
 */
export function needsCompletionTokens({ baseUrl = "", model = "" } = {}) {
  return /(^|\/\/|\.)api\.openai\.com/i.test(baseUrl) && /^(o\d|gpt-([5-9]|\d\d))/i.test(model)
}

// ---- raising it ---------------------------------------------------------------

/** Failed attempts in a row before one step up. */
export const RAISE_AFTER = 2

/**
 * Decide whether to raise the level, after a check. Higher is not better by
 * itself, so it goes up one step only after RAISE_AFTER failed attempts in a
 * row, never past what the model offers, never over a level the user pinned,
 * and not when more than half of the run's token budget is already spent.
 * An attempt is a check after a change: running a test to see it fail, before
 * touching anything, is not one.
 * `state` is kept by the caller: { level, pinned, failed, writes }.
 */
export function afterCheck(state, { passed, writes = 0, provider = {}, spent = 0, budget = 0, listed = null } = {}) {
  if (passed) { state.failed = 0; state.writes = writes; return null }
  if (writes <= (state.writes ?? 0)) return null
  state.writes = writes
  state.failed = (state.failed ?? 0) + 1
  if (state.pinned || state.failed < RAISE_AFTER) return null
  if (budget > 0 && spent > budget / 2) return null
  const want = nextLevel(state.level)
  if (!want) return null
  const t = thinkingFor({ protocol: provider.protocol, baseUrl: provider.baseUrl, model: provider.model, level: want, listed })
  if (t.applied !== want) return null // no such step on this model
  const from = state.level
  state.level = want
  state.failed = 0
  return { from, to: want, why: `${RAISE_AFTER} changes in a row did not pass their check` }
}
