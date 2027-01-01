# B02: which engine runs Alfa's JavaScript on the phone

Status: proposed. B02 is not open yet (A01 is not accepted), and nothing here
has run on a phone.

**Decision.** A small, pure part of Alfa runs in QuickJS-ng. The Kotlin host
owns files, permissions, the model, the journal and verification.

**Deviation from the plan.** The plan asks to try embedded Node 24 first. That
was not done: it needs a V8 source build of hours on this 4-core machine, and
the prebuilt binaries found could not be verified. The plan's fallback (a small
JavaScript subset) was taken without that trial. This needs architectural review.

**Shape.**

- `mobile/entry.mjs` has two functions, `understand(text)` and `step(frame)`.
  It gets no host callbacks, files, network or timers. `mobile/modules.json`
  lists every module it may load.
- The host calls `understand` and freezes the goal before `job.start`.
- `step` returns one frame per line; `JsEngine` adds the length prefixes.

**Added to spec/contracts.md's messages.**

- `draft.put` (engine to host): bounded text under a private draft id.
- `job.start` carries the goal, requirements, restrictions, verbs, schemas,
  profile, budget and revision.
- `model.chunk` may carry `stop`: `stop`, `length` or `error`.
- `tool.result` may carry `error`, `detail`, `revision`, `output`, `operation`.
- `job.finish` carries claims, a reason and optionally a draft. Claims are not
  evidence; the host checks the files.

**Checked on a desktop, 2027-01-01.** `:core:test` with `-PhostNative`: 61 of
61. That includes the real QuickJS and llama.cpp builds for Linux, all 60
sentences of the 30 bilingual cases read the same in Node and QuickJS, refused
messages, and interruption at the export steps. The model there is tiny and
random: it shows the mechanics, not the quality of any answer.

**Open.** No APK, no Android build of the native code, no device, no run with a
real language model, no Node-side test for `mobile/`.
