# Alfa

An engineering agent for your terminal. You say what you want, in Sorani or
English; Alfa works on your real project, runs the project's own checks, and
says plainly what is done and what is not. It is plain Node.js with no
dependencies and talks straight to the AI provider you choose, or to a model on
your own computer.

ئەلفا لە تێرمیناڵدا کار دەکات. بە سۆرانی یان ئینگلیزی پێی بڵێ چیت دەوێت؛ لەسەر
پڕۆژەکەی خۆت کار دەکات، تێستەکانی پڕۆژەکە جێبەجێ دەکات و بە ڕوونی دەڵێت چی
تەواو بووە و چی نەبووە.

Current release: **178.0.0**. The changes on top of it are under "Unreleased" in
[CHANGELOG.md](CHANGELOG.md), which also keeps the notes of every older version.
Alfa was called *forge*: the `forge` command, `FORGE_*` variables, old data and
old config files keep working.

## Start

Needs Node 20 or newer.

```bash
bash install.sh      # or: npm i -g .
alfa                 # first run: provider, model, key, test
alfa doctor          # is everything reachable?
```

## Every day

```bash
alfa                               # chat, with all 31 tools
alfa ask "what does this repo do?" # one quick answer
alfa agent "fix the failing test"  # do the work, then check it
alfa agent --plan "add a login"    # show the plan first, then wait for your yes
alfa agent --tries 3 "task"        # several attempts; the first that passes your tests is used
alfa undo                          # put back what the last edit changed (--run: the whole run)
alfa changes                       # the last run's changes, block by block; keep or drop any
alfa work                          # what is running, waiting and finished
alfa resume                        # continue an earlier conversation
```

In chat, a Linux command runs as in a normal terminal and a sentence goes to the
model. `/status`, `/think`, `/skills` and `/help` are good ones to know.

## What makes it different

**It finishes honestly.** A change is done when a check that loads the changed
code has passed. When you did not ask for one, Alfa runs the test your project
names. If nothing proves the result, it says so instead of saying "done".

**It keeps your limits.** "Do not change `src/api.js`", "stay offline", "no
push", "only write the plan" are enforced by code, in both languages.

**Goals.** Work until a command you name passes, inside limits you set:

```bash
alfa goal "the importer handles 1 GB files" --done "npm test" --budget '2h, 500k tokens, $3'
```

Each round works in its own git worktree and only a measured gain is kept. Your
files change once, when the goal is reached. Without that, they stay as they are
and `--resume` continues.

**One thinking level for every provider.** `--think low|medium|high|xhigh|max`,
sent in the form each model accepts. A level a model does not offer becomes the
nearest one, and you are told.

**Fewer tokens.** Tools the task does not need travel as names, old results
shrink to one line that says how to get them back, and your own rules are never
cut. A test fails when a run starts sending more.

## Tools, skills and other people's projects

```bash
alfa tool make "count the Kurdish words in a file" --in a.txt --out right-answer.txt
alfa add <link|zip|folder>     # look at a skill, plugin, MCP server or rules; install on your yes
alfa project                   # what this project brings: AGENTS.md, CLAUDE.md, .cursor/, .claude/
alfa skills                    # more than 100 come with Alfa
alfa mcp catalog               # 100 known MCP servers
```

A tool Alfa writes is run against the examples you gave. Nothing that was made
or downloaded is used before you approve it, and a changed one asks again.
Instructions written for Cursor or Claude Code are read as they are; their
skills, servers and hooks stay off until you allow them.

## SDKs, without touching your system

```bash
alfa sdk                       # what this project asks for, and what you have
alfa sdk install python        # exact version, source, size and licence; then your yes
alfa sdk check                 # build and test with it, keep the versions as evidence
```

Node, Python, JDK, Gradle, Android, Go and Rust. Each comes from its own
publisher, is compared with the publisher's checksum and is kept in Alfa's folder.

## Where it works

The task decides. Name a file, folder, zip, project or GitHub link and the run
moves there; name nothing and it works where you started it.

| The task says | Alfa works in |
|---|---|
| `fix the bug in ~/projects/app/src/main.py` | the project that file is in |
| `fix the tests in ~/Downloads/proj.zip` | the zip, unpacked in Alfa's folder |
| `create a new project in ~/projects/todo` | that folder, created |
| `fix my shop project` | a local project with that name; two matches: it asks |
| `audit me/app` | that GitHub repository, cloned or reused |

Started inside a project, Alfa stays there unless the task plainly names another
one. Once a folder is chosen, file tools and shell file commands that write
outside it are refused. Programs the model runs (`node`, `python`) are not inspected.

## Your data and your keys

Chats, memory, checkpoints, caches and downloads live in one place, `data`
inside Alfa's own folder (`~/.alfa` when that folder is not writable). API keys
are separate, in `~/.config/alfa/keys.json`, readable only by you.

```bash
alfa data status               # where everything is
alfa data migrate              # copy data of an older forge; nothing old is deleted
```

`ALFA_HOME=/some/dir` puts it elsewhere.

## How much Alfa may do alone

By default it does not stop to ask before commands and edits. `alfa yolo` lists
each layer and its state. `alfa --safe …` brings the questions back for one run,
`alfa yolo off` for good. What you forbid in the task itself holds either way.
Alfa does not merge, publish or sign by itself.

`ALFA_SECURITY_MODE=off` switches the protective layers off for local
development and tests. `NODE_ENV=production` switches them on again.

## On the phone

[`android/`](android/README.md) is a private test app for arm64 phones with
Android 10 or newer, in Sorani and English: separate chats, an agent that works
on your projects' files step by step, several chats at work at once, and undo for
every change. It can work in your GitHub repositories and open a draft pull request
when you press the button, and it runs Python, JavaScript, TypeScript and web pages
on the phone to test its own work. Give it a goal and it works in rounds until
programs show that the goal is reached. It looks closely at your pictures, edits them on
the phone, and can have new ones made with your own key after showing the price. Work
goes on after a lost connection or when Android closed the app. The Trading Studio runs simulations on
the phone. Models you import, as GGUF or LiteRT-LM files, can run the engineering agent locally, and up to three
more models can answer a message beside the main one. ZIP files go in and out, and GitHub is connected inside the chat.
No model ships with the APK. Both Android builds support the on-device agent.
The combined app has not been
tested on a real phone yet. The plan it follows is
[plan 3.1](docs/android-master-plan/MASTER-PLAN-3.1.md)
([بە سۆرانی](docs/android-master-plan/README.md)).

## Developing Alfa

```bash
npm test                       # everything, including packaging and end-to-end
ALFA_FAST=1 npm test           # the Node suites only
alfa bench                     # decision benchmark, no model needed
alfa eval                      # real coding tasks with hidden tests; needs a model
npm run measure                # speed, size and benchmark numbers to compare
```

[ARCHITECTURE.md](ARCHITECTURE.md) explains how the parts fit together.
