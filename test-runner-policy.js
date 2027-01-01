/**
 * Test-runner resource policy.
 *
 * Keeps the existing Forge process policy intact while giving npm test its own
 * stricter safety envelope. The test runner can be much more process-heavy than
 * a normal agent run because suites create PTYs, mock servers, MCP/LSP stubs and
 * child shells at the same time.
 */
import os from "node:os"

// os.cpus() returns [] on some kernels/containers (seen on Node 22 under
// cgroup-limited hosts and Android/Termux), which made every caller see
// "0 cores" -> tier low -> concurrency 1. availableParallelism() still knows
// the real count, so fall back to it, and never report fewer than 1.
function cpuCount() {
  let n = 0
  try { n = os.cpus()?.length || 0 } catch { n = 0 }
  if (n > 0) return n
  try { n = typeof os.availableParallelism === "function" ? os.availableParallelism() : 0 } catch { n = 0 }
  return n > 0 ? n : 1
}

export const TEST_DEFAULT_PER_CHILD_MB = 220
export const TEST_HEADROOM_MB = 700
export const TEST_MAX_CONCURRENCY = 4
export const TEST_ANDROID_MAX_CONCURRENCY = 2

export function testConcurrency({ profile, requested = null, android = false, perChildMB = TEST_DEFAULT_PER_CHILD_MB, headroomMB = TEST_HEADROOM_MB } = {}) {
  const p = profile ?? {
    cores: cpuCount(),
    freeMB: 0,
    totalMB: Math.round(os.totalmem() / 1024 / 1024),
    tier: "normal",
  }
  const explicit = Number(requested)
  const byMemory = Math.max(1, Math.floor(Math.max(0, Number(p.freeMB) - headroomMB) / Math.max(1, perChildMB)))
  const byCore = Math.max(1, Number(p.cores || 1))
  let cap = Math.min(byMemory, byCore, TEST_MAX_CONCURRENCY)
  if (p.tier === "low") cap = 1
  if (android) cap = Math.min(cap, TEST_ANDROID_MAX_CONCURRENCY)
  // An explicit value remains useful, but it is now a REQUEST rather than a
  // promise to ignore the safety envelope. CI/desktop users can intentionally
  // bypass this with FORGE_TEST_UNSAFE_CONCURRENCY=1.
  if (Number.isFinite(explicit) && explicit > 0) cap = Math.min(Math.floor(explicit), cap)
  return Math.max(1, cap)
}

// v213: suites that run the whole `forge bench` (twice, in test-benchsuite).
// Their time grows with every bench case a release adds — 111s at v210, 117s
// at v212, past the 120s bound at v213 while four suites ran at once. They are
// named here and given 5 minutes; every other
// node suite keeps the 120s bound that catches a leaked handle.
const WHOLE_BENCH_SUITES = new Set(["test-benchsuite.mjs"])

export function suiteTimeoutMs({ command = "node", args = [], env = process.env } = {}) {
  const explicit = Number(env.FORGE_SUITE_TIMEOUT_MS)
  if (Number.isFinite(explicit) && explicit > 0) return explicit
  if (command === "bash") return 15 * 60 * 1000
  return WHOLE_BENCH_SUITES.has(String(args?.[0] ?? "")) ? 5 * 60 * 1000 : 120 * 1000
}

export function shouldForceUnsafeConcurrency(env = process.env) {
  return String(env.FORGE_TEST_UNSAFE_CONCURRENCY || "") === "1"
}
