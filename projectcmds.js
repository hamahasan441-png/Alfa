/**
 * Alfa — the commands about a project and what was added to Alfa for it:
 * project, add, bundles, remove, work, changes and sdk (plan 3.1, 6b and 8a).
 * forge.js hands them over; each prints for a person, or JSON with --json.
 */
export const PROJECT_COMMANDS = {
  async project({ flags, positional, config, json, emitJson, say: { ok, info, err }, color: { bold, dim, green, yellow, red, cyan }, fail }) {
    // files this project has for agents: what is used, what waits for a yes
    const R = await import("./projectrun.js")
    const F = await import("./projectfiles.js")
    const cwd = process.cwd()
    const sub = (positional[1] || "show").toLowerCase(), name = positional.slice(2).join(" ").trim()
    const p = R.readProject(cwd)
    if (sub === "show" || sub === "list") {
      const approved = R.readApprovals(cwd)
      if (json) { emitJson({ root: p.root, instructions: p.instructions.map((i) => i.file), rules: p.rules.map(({ file, when, globs, description }) => ({ file, when, globs, description })), nested: F.nestedFolders(p.root), agents: p.agents.map(({ name, file }) => ({ name, file })), commands: p.commands.map(({ name, file }) => ({ name, file })), needApproval: R.approvable(p).map((a) => ({ kind: a.kind, name: a.name, file: a.file, shows: a.shows, state: R.stateOf(a, approved) })), ignored: p.ignored }); return }
      for (const l of R.formatProject(p, approved, { nested: F.nestedFolders(p.root), color: { bold, dim, green, yellow } })) console.log(l)
      return
    }
    if (sub === "allow") {
      const { canAsk, confirmUser } = await import("./ask.js")
      const list = R.approvable(p).filter((a) => !name || a.name === name || a.key === name)
      if (!list.length) { err(name ? `this project has no skill, server or hook named "${name}" — see: alfa project` : "nothing here needs a yes"); process.exit(1); return }
      if (json || !canAsk()) { err("a person has to approve this at a terminal: alfa project allow" + (name ? ` ${name}` : "")); process.exit(1); return }
      const approved = R.readApprovals(cwd)
      for (const a of list) {
        if (R.stateOf(a, approved) === "on") { info(`${a.kind} ${a.name} is already on`); continue }
        console.log(`\n${bold(`${a.kind} ${a.name}`)}  ${dim(a.file)}\n  ${a.shows}`)
        if (await confirmUser(a.kind === "hook" ? "Let it run at that moment, in this project?" : a.kind === "skill" ? "Let Alfa use this skill here?" : "Let Alfa start and use this server here?")) { R.approve(cwd, a, { approved: true }); ok("on") } else info("left off")
      }
      return
    }
    if (sub === "deny") {
      const gone = R.revoke(cwd, name)
      if (gone.length) ok(`off: ${gone.join(", ")}`); else { err(`nothing named "${name}" was on`); process.exit(1) }
      return
    }
    err("use: alfa project [show] | alfa project allow [name] | alfa project deny <name>"); process.exit(1)
    return
  },

  async add({ flags, positional, config, json, emitJson, say: { ok, info, err }, color: { bold, dim, green, yellow, red, cyan }, fail }) {
    // a GitHub link, .zip or folder with a skill, plugin, MCP server or rules
    const B = await import("./bundle.js")
    const src = positional.slice(1).join(" ").trim()
    if (!src) return fail("usage: alfa add <GitHub link | file.zip | folder> [--here]")
    const seen = await B.lookAt(src)
    if (!seen.ok) return fail(seen.error)
    if (json) { const b = seen.bundle; emitJson({ kind: seen.kind, name: b.name, version: b.version, skills: b.skills.map((x) => x.name), agents: b.agents.map((x) => x.name), commands: b.commands.map((x) => x.name), servers: b.servers.map((x) => x.name), hooks: b.hooks.map((x) => x.shown), rules: seen.rules, ignored: b.ignored, installed: false }); return }
    for (const l of B.formatBundle(seen, { color: { bold, dim, yellow } })) console.log(l)
    const { canAsk, confirmUser } = await import("./ask.js")
    if (!canAsk()) { info("nothing was installed: a person has to say yes at a terminal"); return }
    if (flags.here === true) {
      if (!seen.rules.length) return fail("it has no rules or AGENTS.md to copy")
      if (!(await confirmUser(`Copy ${seen.rules.join(", ")} into this project?`))) { info("nothing was copied"); return }
      const c = B.copyRules(seen, process.cwd(), { approved: true })
      ok(`${c.copied.length} file(s) copied${c.kept.length ? `; ${c.kept.length} left as they are because the project already has them: ${c.kept.slice(0, 5).join(", ")}` : ""}`)
      return
    }
    if (seen.kind === "unknown") return fail("Alfa found nothing in it that it can use")
    if (!(await confirmUser("Install it?"))) { info("nothing was installed"); return }
    const r = B.installBundle(seen, { approved: true })
    if (!r.ok) return fail(r.error)
    ok(`${r.entry.name} installed${r.replaced && r.replaced !== r.entry.version ? ` (was ${r.replaced})` : ""} — take it out again with: alfa remove ${r.entry.name}`)
    if (seen.bundle.servers.length || seen.bundle.hooks.length) info("its servers and hooks are still off: alfa project allow")
    return
  },

  async bundles({ flags, positional, config, json, emitJson, say: { ok, info, err }, color: { bold, dim, green, yellow, red, cyan }, fail }) {
    const all = (await import("./bundle.js")).listBundles()
    if (json) { emitJson({ bundles: all.map(({ name, version, description, source, at, files }) => ({ name, version, description, source, installedAt: at, files })) }); return }
    if (!all.length) console.log(dim("no bundles installed — alfa add <GitHub link | file.zip | folder>"))
    for (const b of all) console.log(`${bold(b.name.padEnd(20))} ${b.version === "0" ? "" : b.version}  ${b.description}\n${dim(`  from ${b.source}`)}`)
    return
  },

  async remove({ flags, positional, config, json, emitJson, say: { ok, info, err }, color: { bold, dim, green, yellow, red, cyan }, fail }) {
    const r = (await import("./bundle.js")).removeBundle(String(positional[1] ?? ""))
    if (!r.ok) { err(r.error); process.exit(1); return }
    ok(`${r.entry.name} is gone: its skills, sub-agents, commands, servers, hooks and approvals`)
    return
  },

  async work({ flags, positional, config, json, emitJson, say: { ok, info, err }, color: { bold, dim, green, yellow, red, cyan }, fail }) {
    const { listWork, formatWork } = await import("./worklist.js")
    const items = await listWork(process.cwd(), { max: flags.all === true ? 200 : 20 })
    if (json) { emitJson({ items }); return }
    for (const l of formatWork(items, { width: process.stdout.columns || 100, color: { bold, dim, green, yellow, red, cyan } })) console.log(l)
    return
  },

  async changes({ flags, positional, config, json, emitJson, say: { ok, info, err }, color: { bold, dim, green, yellow, red, cyan }, fail }) {
    // what the last run changed, block by block
    const C = await import("./changes.js")
    const [, sub = "", file = "", which = ""] = positional
    if (sub === "drop" || sub === "keep") {
      if (sub === "drop" && !file) return fail("usage: alfa changes drop <file> [1,3-4]")
      const r = sub === "drop" ? C.dropBlocks(process.cwd(), file, which) : C.keepBlocks(process.cwd(), file, which)
      if (!r.ok) return fail(r.error)
      if (json) { emitJson(sub === "drop" ? { dropped: r.dropped.length, file: r.file, removedFile: r.removedFile } : r); return }
      ok(sub === "drop" ? `${r.file}: ${r.removedFile ? "the new file was taken away" : `${r.dropped.length} block(s) put back as they were`} — alfa undo brings them back` : `${r.blocks} block(s) in ${r.files} file(s) kept`)
      return
    }
    const c = C.runChanges(process.cwd())
    if (json) { emitJson({ runId: c.runId, files: c.files.map(({ rel, created, removed, why, blocks }) => ({ file: rel, created, removed, why, blocks })) }); return }
    for (const l of C.formatChanges(c, { only: sub || null, color: { bold, dim, green, red } })) console.log(l)
    if (c.files.some((f) => f.blocks.length)) console.log(dim("  alfa changes drop <file> [1,3] puts blocks back  •  alfa changes keep [file] [2] marks them as looked at"))
    return
  },
  async sdk({ flags, positional, config, json, emitJson, say: { ok, info, err }, color, fail }) {
    const S = await import("./sdk.js")
    const { SDK_NAMES } = await import("./sdkneeds.js")
    const cwd = process.cwd(), [, sub = "show", name = ""] = positional
    if (sub === "show" || sub === "list") {
      const status = S.sdkStatus(cwd), all = S.listSdks()
      if (json) { emitJson({ project: status.map(({ dir, ...n }) => n), installed: all.map(({ tool, version, bytes, installedAt, dir }) => ({ tool, version, bytes, installedAt, dir })) }); return }
      for (const l of S.formatSdks(status, all, { config, color })) console.log(l)
      return
    }
    if (sub === "remove") {
      const r = S.removeSdk(name)
      if (!r.ok) return fail(r.error)
      if (json) emitJson(r); else ok(`${r.gone.join(", ")} removed, ${S.sizeText(r.bytes)} freed`)
      return
    }
    if (sub === "check") {
      // the project's own check, or the command after `check`, with its SDKs
      const { checkWithSdks } = await import("./sdkcheck.js")
      const r = await checkWithSdks({ cwd, config, command: positional.slice(2).join(" ").trim(), show: !json })
      if (json) emitJson(r)
      if (!r.ran) return json ? process.exit(1) : fail(r.why)
      if (!json) (r.exitCode === 0 ? ok : err)(`${r.command} ended with exit code ${r.exitCode}${r.versions.length ? ` — ${r.versions.join(", ")}` : ""}`)
      if (r.exitCode !== 0) process.exit(r.exitCode)
      return
    }
    if (sub !== "install" && sub !== "update") return fail("use: alfa sdk | alfa sdk install <name[@version]> | alfa sdk update [name] | alfa sdk remove <name[@version]> | alfa sdk check [command]")
    const { offerFor } = await import("./sdksources.js")
    const { projectNeeds } = await import("./sdkneeds.js")
    const jobs = []
    if (sub === "install") {
      const [tool, version = ""] = name.toLowerCase().split("@")
      const needs = name ? [] : S.sdkStatus(cwd).filter((n) => n.state === "missing")
      if (name) {
        if (!SDK_NAMES[tool]) return fail(`Alfa knows ${Object.keys(SDK_NAMES).join(", ")} — not "${tool}"`)
        const need = version ? null : projectNeeds(cwd).find((n) => n.tool === tool) ?? null
        jobs.push({ tool, range: version || need?.range || "", buildTools: need?.buildTools, need })
      } else if (!needs.length) { if (json) emitJson({ installed: [] }); else info("nothing this project asks for is missing"); return }
      for (const n of needs) jobs.push({ tool: n.tool, range: n.range, buildTools: n.buildTools, need: n })
    } else {
      const have = S.listSdks().filter((s) => !name || s.tool === name.split("@")[0])
      if (!have.length) return fail(name ? `Alfa has no ${name} installed` : "Alfa has installed no SDK yet")
      for (const s of have) jobs.push({ tool: s.tool, range: S.lineOf(s), old: s })
    }
    const { canAsk, confirmUser } = await import("./ask.js")
    const done = [], offers = []
    let failed = 0
    for (const j of jobs) {
      let offer
      try { offer = await offerFor(j.tool, j) } catch (e) { failed++; if (json) offers.push({ tool: j.tool, error: e.message }); else err(e.message); continue }
      const { licence, files, ...rest } = offer
      offers.push({ ...rest, licence: licence.name, licenceUrl: licence.url, files: files.map((f) => ({ url: f.url, algo: f.algo, checksum: f.sum, size: f.size })) })
      if (json) continue
      if (j.old && j.old.version === offer.version) { info(`${SDK_NAMES[j.tool]} ${offer.version} is already the newest of its line`); continue }
      console.log("")
      for (const l of S.formatOffer(offer, j.need, color)) console.log(l)
      if (j.old) console.log(`  ${color.dim("replaces ")} ${j.old.version}`)
      if (!canAsk()) { info("nothing was installed: a person has to say yes at a terminal"); continue }
      if (licence.text && (await confirmUser("Read the licence first?"))) console.log(`\n${licence.text}\n`)
      if (!(await confirmUser(licence.text ? "Do you accept this licence, and shall Alfa install it?" : "Install it?"))) { info("nothing was installed"); continue }
      const ac = new AbortController(), stop = () => ac.abort()
      process.once("SIGINT", stop)
      let shown = -1
      const r = await S.installSdk(offer, { approved: true, config, signal: ac.signal, onProgress: (n, total) => { const pc = total ? Math.floor((n / total) * 100) : 0; if (process.stdout.isTTY && pc !== shown) { shown = pc; process.stdout.write(`\r  ${"█".repeat(Math.round(pc / 4)).padEnd(25, "░")} ${pc}%`) } } })
      process.removeListener("SIGINT", stop)
      if (process.stdout.isTTY) process.stdout.write("\r\x1b[K")
      if (!r.ok) { failed++; err(r.error); continue }
      if (j.old && !r.already) S.removeSdk(`${j.old.tool}@${j.old.version}`)
      done.push(offer.version)
      ok(r.already ? `${SDK_NAMES[j.tool]} ${r.version} was already here` : `${SDK_NAMES[j.tool]} ${r.version} installed (${S.sizeText(r.bytes)}) — Alfa uses it in projects that ask for it; take it out with: alfa sdk remove ${j.tool}@${r.version}`)
    }
    if (json) emitJson({ offers, note: "nothing is installed with --json: a person has to say yes at a terminal" })
    if (failed) process.exit(1)
  },
}

export async function runProjectCommand(name, ctx) {
  const fail = (why) => { if (ctx.json) ctx.emitJson({ error: why }); else ctx.say.err(why); process.exit(1) }
  return PROJECT_COMMANDS[name]({ ...ctx, fail })
}
