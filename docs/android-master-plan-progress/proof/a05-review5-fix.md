# Fifth review: quoted-prohibition regression fixed (2027-01-01)

Reviewer finding: the fourth-review quote strip in `goal-contract.js` removed
*all* quoted spans before reading prohibitions, so a quoted object of an outer
prohibition was lost. Reproduced at `b4369a2`:

- `Do not run "git push".` → `prohibitedCommands` `[]` (at `957ba8d` it was
  `["push"]`).
- `Do not "modify the database".` → `[]` (at `957ba8d` it was `["database"]`).
- Curly quotes behaved the same.

The document-material case that the fourth review fixed must stay right:
`Write in README.md: “Do not modify any database file”.` has no enforced
limit, because that quote is text to write.

## Fix at 21a0e03

`goal-contract.js` now replaces a quoted span with `_` only when the span
contains its own prohibition (for example `Do not ...`) or follows a content
cue (message, label, title, text, say/mention, colon, and similar). A quote
that is the object of an outer prohibition is kept, so `Do not run "git push"`
and `Do not "modify the database"` still create `no_push` and `no_database`.
The database rule also recognises the Sorani words for database (`داتابەیس`,
`بنکەدراوە`, `بنکەیدراوە`) when they are inside a direct quoted prohibition.

Observed after the fix (limits include requestlimits + prohibited commands +
protected targets):

| Request | Result |
|---|---|
| `Do not run "git push".` | `["no_push"]` |
| `Do not "modify the database".` | `["no_database"]` |
| `Do not run “git push”.` | `["no_push"]` |
| `Do not “modify the database”.` | `["no_database"]` |
| `«git push» مەکە.` | `["no_push"]` |
| `دەستکاریی «داتابەیس» مەکە.` | `["no_database"]` |
| `Write in README.md: “Do not modify any database file”.` | `[]` |
| `Write in rules.md: “Do not delete the files”.` | `[]` |
| `Delete the message “Do not change any file” from messages.json.` | `[]` |
| `لە README.md بنووسە: «هیچ فایلی داتابەیس دەستکاری مەکە».` | `[]` |
| `Do not modify “config.json”.` | `["protect:config.json"]` |
| `فایلی «config.json» دەستکاری مەکە.` | `["protect:config.json"]` |

The direct-quoted and material-text controls, including Sorani twins, are
pinned in `tests/test-sorani.mjs` §3d.

## Checks after the fix (Node v24.22.1, fresh FORGE_HOME)

| Command | Result | Exit |
|---|---|---:|
| `FORGE_BROWSER=0 node tests/test-sorani.mjs` | 164 passed, 0 failed | 0 |
| `node tests/test-model-scope.mjs` | 60 passed, 0 failed | 0 |
| `node tests/test-strategic-gaps.mjs` | 31 passed, 0 failed | 0 |
| `node tests/test-audit-completion.mjs` | 63 passed, 0 failed | 0 |
| `node tests/test-plan-chat.mjs` | 48 passed, 0 failed | 0 |
| `node tests/test-router.mjs` | 144 passed, 0 failed | 0 |

Full fast lanes, security lanes, package, clean-room and e2e at revision
`21a0e03` are recorded in `proof/a06-2027-01-01.md`. No Android device, live
model or Sorani native speaker was used; this remains host-scope evidence.

## Independent verification

Freebuff auditor (independent review agent) reproduced these cases, reran
`tests/test-sorani.mjs` (164 passed, 0 failed) and accepted A05 host PASSED at
`21a0e03` on 2027-01-01. Limits remain: no device, live model or Sorani native
speaker.
