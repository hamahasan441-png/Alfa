/**
 * Alfa — the check a project names, run by Alfa itself (plan 3.1, increment 4).
 *
 * Finished work used to stay WAITING for a test nobody ran, while the project
 * said in its own manifest how it is tested. When evidence is missing, Alfa
 * runs that command once per state of the files:
 *
 *   1. `agent.check` in the user's own config (a project file cannot set it)
 *   2. the command verify.js reads from the project's manifest or CI
 *
 * Never an invented command. A command from the project passes the same rule
 * the read-only verifier obeys, and a request that says "run no commands" is
 * obeyed. When the check cannot settle it, questionFor() asks ONE thing.
 */
import { focusedVerify } from "./verify.js"
import { execTool, makeToolContext, verificationAllows } from "./tools.js"
import { requestLimits } from "./requestlimits.js"
import { prohibitedCommands, commandBreaksProhibition } from "./goal-contract.js"
import { exitMarkerCode } from "./cmdout.js"

/** { command, mine, why } — command null when there is none, or none may run. */
export function namedCheckFor({ cwd = process.cwd(), config = null, objective = "", files = [] } = {}) {
  const own = typeof config?.agent?.check === "string" ? config.agent.check.trim() : ""
  const found = own ? { command: own, ciCommand: "" } : focusedVerify(cwd, files)
  const command = found.command || ""
  if (!command) return { command: null, mine: false, named: null, why: "the project names no check" }
  const no = (why) => ({ command: null, mine: Boolean(own), named: command, why })
  const limits = requestLimits(objective)
  const has = (k) => (Array.isArray(limits) ? limits.some((l) => (l?.id ?? l?.kind ?? l) === k) : Boolean(limits?.[k]))
  if (has("no_run")) return no("you asked for no commands")
  if (commandBreaksProhibition(prohibitedCommands(objective), command)) return no("your request forbids it")
  if (own) return { command: own, mine: true, named: own, why: "" }
  const allowed = [found.ciCommand, command].filter(Boolean).find((c) => verificationAllows("bash", { command: c }).ok)
  return allowed ? { command: allowed, mine: false, named: command, why: "" } : no("it is not a command Alfa may run on its own")
}

/** Run it. { ran, command, exitCode, output, why }; a check that did not finish is not a verdict. */
export async function runNamedCheck({ cwd = process.cwd(), config = null, objective = "", files = [] } = {}) {
  const c = namedCheckFor({ cwd, config, objective, files })
  if (!c.command) return { ran: false, ...c }
  const { ctx } = makeToolContext({
    cwd, root: cwd, mode: c.mine ? "default" : "verifier", readOnly: !c.mine, assumeYes: c.mine,
    timeoutSec: Math.max(Number(config?.agent?.timeoutSec) || 0, 300),
    confine: config?.tools?.confine?.root ? config.tools.confine : null,
  })
  const output = String(await execTool(ctx, "bash", { command: c.command }))
  if (/^(?:BLOCKED|ERROR)\b/.test(output)) return { ran: false, ...c, command: null, why: output.split("\n")[0].slice(0, 200) }
  if (/timed out after/i.test(output)) return { ran: false, ...c, command: null, why: "it did not finish in the time allowed" }
  return { ran: true, ...c, exitCode: exitMarkerCode(output) ?? 0, output }
}

/** The one question that would let the task finish. */
export function questionFor({ check = null, v = {}, taskId = "", files = [] } = {}) {
  const resume = (say) => `\`alfa tasks --resume ${taskId} "${say}"\``
  const what = files.slice(0, 2).join(", ") || "this change"
  if (check?.named && !check.command && !check.ran) return `May I run \`${check.named}\`? I did not, because ${check.why}. To allow it: \`alfa config set agent.check "${check.named}"\`, then ${resume("continue")}.`
  if (check?.ran || v.why) return `No test checks ${what}${v.why ? ` (${v.why})` : ""}. Shall I write one? If yes: ${resume(`write a test for ${what}`)}. If not, the change is in place, unproven.`
  return `Which command checks ${what}? Save it with \`alfa config set agent.check "<command>"\`, then ${resume("continue")}.`
}
