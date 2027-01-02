# Alfa for Android

A private development app for an arm64 phone, Android 10 (API 29) or later, in
Sorani and English, light and dark. One source, two apps that can be installed
side by side:

| Build | Package | Network | Answers |
|---|---|---|---|
| `connected` | `org.alfa.mobile` | internet permission | connected provider and optional on-device AI |
| `offline` | `org.alfa.mobile.pilot` | no internet permission | sample chat and optional on-device AI |

**There is no model inside either app.** The connected app asks a provider you
choose, with your own key: OpenRouter, Anthropic, OpenAI, Gemini, DeepSeek, Groq,
Mistral, xAI, or your own compatible server (Ollama, LM Studio). The separate Trading Studio can request public market data when you confirm a download, when you test a
strategy, and once a minute while you look at an account with pretend money.

## Adaptive on-device agent · Android 0.14.0-dev

- In **Settings → Project memory**, switch note access off to stop reading and
  adding project notes on new requests. Existing notes stay until you forget
  them. This setting covers both connected and on-device chats. It does not
  remove text already in a conversation or change the separate chat history setting.
- The on-device agent ranks saved notes from this project using sparse TF-IDF
  word vectors, with Sorani/Arabic keyboard normalization and recency as the
  tie-breaker. It reserves up to 900 characters for up to five complete notes
  in the local system prompt. Recent notes fill spare slots. The index lives
  only for the request. No extra inference, downloads or server are needed.
- **On-device AI** shows available RAM, core count and the current ceiling for a
  new turn. CPU/GPU selection remains manual. Calls share a ceiling that can
  fall during a turn. Moderate heat or battery saver limits a turn to six
  calls. Severe heat or Android low memory blocks new inference, including
  the separate model chat. A running generation is not interrupted by polling.
- Before a local turn with file changes finishes successfully, Alfa checks
  the final project state under its file lock. The chat records a match for
  saved text, a document reference or a deletion. Failed reads and mismatches
  leave the turn unconfirmed. This checks persistence at that moment. It
  does not certify document rendering, program behavior or factual accuracy.
  Running one program no longer marks every changed program as tested.

### Several models for one message

Tap the model's name at the top of a chat. **Main model** is the one that answers you and
does the work. Under **Together** choose up to three more, from any provider you connected
or from the models on the phone.

- They answer the same message at the same time, each without hearing the others. The main
  model then gets their answers and says what it makes of them: where they agree, where
  they differ, and which it followed. Each answer stays in the chat and opens with a tap.
- They may read the project's files and never change one. Models on the phone get no tools
  for this. One that fails is shown as failed and the rest go on.
- Each uses tokens of its own, which the message counts. When *Sending chats to the
  provider* is set to ask, the question names every provider that will hear it.
- While the main model is one on the phone, only models on the phone answer with it, and
  nothing leaves.
- A workflow has helpers of its own, so the others are not asked there.

### GGUF and LiteRT-LM files

**On-device AI** imports `.gguf` as well as `.litertlm` files, and keeps several at once.
No model is inside the app; you choose the files.

- GGUF files run on llama.cpp 1.3.0, built with the app from its released source, whose
  SHA-256 `gradle/verification-metadata.xml` pins. It always uses the processor, with the
  library that fits the phone's ARM generation. LiteRT-LM files may also use the GPU.
- The chat form that the file carries is used. Control words inside your text or files
  are made harmless first, so they cannot end a turn. What a model thinks is not shown.
- A conversation may hold up to 8,192 tokens, or fewer when the model was trained on fewer.
  What did not change since the last step is not read again.
- Only models that write text work. A file split into parts must be joined first. As a start
  take one of 1–4 billion parameters in `Q4_K_M`; its file must fit into free memory.
- Tried on a computer with three real models and in the tests with a tiny one made on the
  spot. **Speed and heat on a real phone have not been measured.**

### Trading Studio and on-device AI

Open **Trading Studio** in the drawer. Both builds work without a server or a model.
Start with the 480 synthetic hourly candles or use **Change data** to import
one CSV of 32–10,000 closed candles, at most 2 MiB. The header is
`timestamp,open,high,low,close,volume`. Supply increasing UTC open times
(ISO instants, Unix seconds or milliseconds), positive prices and nonnegative
volumes. Use equally spaced bars without gaps. Split sessions with market
closures before importing. A new series replaces the previous private copy.
Selecting the sample removes it. In the connected build only, BTC/USDT and
ETH/USDT fetch one public hourly Binance Spot snapshot after confirmation.
There is no background feed, broker login or order placement.

- **Strategies** holds rules in words, such as `close > sma(200) and rsi(n) crosses above 30`,
  with a stop in percent or ATR and numbers to choose from. Write them, begin from one of five well
  known ones, or tell Alfa in a chat what you are looking for. A test takes up to 10,000 closed candles
  (15m, 1h, 4h or 1d) of one to five Binance Spot markets, or the Studio's own data, and walks forward in
  six steps: numbers are chosen on past candles only and used on the next ones, for a
  position that is entered at the next open. Beside it stand double costs, buy and hold,
  numbers that differ a little, and how the same rules look with hindsight.
  The newest fifth of the candles is opened once in a test, and only when every other check has passed.
  The verdict is *Promising*, *Too little evidence* or *Did not hold*. Every try is kept and counted,
  also the failed ones, and each one raises the bar for the check against luck. That count cannot be lowered by
  deleting a result. Candles the exchange does not have are filled in flat.
- **Live prices, pretend money**: a tested strategy can follow a market from now on. Its rules
  and numbers are fixed when it begins, and nothing is decided on a candle that closed
  before that. Where it stands is worked out again from the candles each time, so nothing is missed
  while the app is closed. Prices refresh once a minute while the screen is open. There are
  no notifications. Up to 12 accounts run at once, each for about 9,000 candles.
  Sell short is simulated without borrowing costs.
- In a chat, `test_strategy`, `market_data`, `paper_trade` and `strategy_book` do the same, with the web switched
  on. Without it only a CSV of the project can be tested. Helpers may test, but not begin or end an account.
  The skill `strategy-research` tells the model to have a reason before each test and to say plainly what failed.
- The book and the accounts are part of a backup. Fetched candles are not.
- **Backtest** uses the signal on a closed bar and enters at the next open.
  Pick EMA 9/21, RSI 14 recovery or a 20-bar Donchian breakout. Long and short
  positions are simulated with a 1× notional cap. Set fees and slippage per side.
  Stops take priority if the bar reaches both levels. The last bar closes any
  remaining position. The one-series simulation omits financing, borrowing and
  order-book depth. The risk budget does not bound losses through a price gap.
  Export the ledger as CSV or share the summary. Drawdown uses closing equity.
  With six or more trades, 250 seeded bootstrap samples of net trade outcomes
  give an illustrative 95th percentile drawdown.
- **Full screen chart**, from the button beside the candles: drag, pinch, and press long for exact prices, with
  averages of 20, 50 and 200 candles and a mark where each trade of the backtest began and ended. It is TradingView's open
  Lightweight Charts, inside the app and without a network.
- **Research** compares three rolling windows with normal and doubled costs.
  The optional nine-rule challenge selects on the first 70% of history, then
  checks one frozen rule on the last 30%. Repeated tuning on this series
  invalidates the independence of the final test. No result predicts profit.
- **Paper** advances one or twenty bars at a time, or to the end. Three strategies
  share an account equally. Daily, weekly and peak drawdown limits pause entries
  at 2%, 5% and 10%. The saved replay cursor rebuilds state from the series.
  Changing settings resets it. Open positions are marked to market.
- The engineering agent can use `backtest_csv` on a CSV in its current project
  with default settings. It cannot read the separate Studio import through that
  tool. The active model receives the summary.
- **On-device AI** in the drawer runs models in a process of their own, as FOT does.
  Import a trusted ARM64-compatible `.litertlm` or `.gguf` model, preferably with its
  publisher's SHA-256. Start with CPU. GPU support depends on the device.
  There are no bundled weights. The temporary text chat on this screen has no tool or order access.
  **Ask local AI** prepares a report for review before you send it locally.
  Its chat is temporary. Imported models and series are outside project backups.

### On-device agent

Choose **On-device AI → Use in main chat** to enable the imported model for saved chats,
workflows, helpers, goals and **Settings → Try out the model**. The CPU or GPU choice is
saved with the model fingerprint on this device. A missing or replaced model stops the
turn until you select a model again. The app never falls back to a provider. To leave this
mode, turn off the local agent in On-device AI. A chat with local turns needs consent before
it can be sent to a provider. Separate actions such as downloading market data still use
the network in the connected build.

- Chat is text only. Auto and Agent expose the current project's local tools including
  enabled skills, code execution and CSV backtests. Plan keeps its read-only permissions.
  File approvals and undo follow the usual settings. Cloud helpers, web, MCP, discovery
  and GitHub requests are excluded from local inference. Only cached repository branches work.
  PDF and Word files can be read, made and changed. Seeing pages, work on pictures, the tools
  of the phone and looking into earlier chats need a provider.
- A turn of the phone model that Android cut off does not go on with a provider by itself, and
  `search_chats` never shows a provider a chat that the phone model took part in.
- The model must follow the single-call text protocol. Alfa validates JSON against the
  current tool schema and routes accepted calls through the usual Agent checks. Some
  models will only reply in prose. Use a short task and a model trained for instructions.
- Context is bounded to 11,500 characters. Older history and large results may be shortened.
  Oversized current requests and image attachments are rejected. The service runs one
  generation at a time. Depending on free RAM, model size, core count and power saving,
  a turn starts with 6, 12 or 24 inference calls shared across its workers. Android low-memory and
  severe thermal signals pause further work until a retry. The per-turn limits still apply.
  Local token counts are estimates and do not consume the provider's monthly allowance.
- For a device check, select **Before every change**, then ask the agent to calculate
  17 × 9 and save the result to a Markdown file. Check the approval, the file, undo and
  stopping a turn. Run the built-in tasks on CPU before trying GPU. The emulator test
  scripts generation and exercises the real tools and permissions without model weights.

The trading code adapts Foxtrader revision `64a81ea` and FOT revision `8b5295ab`.
The two paths use the same fills and costs in Alfa. They do not reproduce the
full source apps or deploy FOT's overnight research service.

## Chat

- **Separate chats**, each with its own history and unsent message. New chat,
  search, rename, pin, share, delete, and a branch from any earlier message.
- **Five modes.** *Auto* decides whether to answer or to work. *Chat* only
  answers. *Agent* works through the task until its own plan has nothing open.
  *Plan* reads and changes nothing. *Meta* uses three roles, one after another:
  a planner, a worker, and a checker who did not do the work.
- **Thinking level**, in the form each model accepts.
- **Real work on the files of the chat's project**: list, read, search, write,
  edit and delete, a map of what each file defines and uses, a visible plan, exact arithmetic, and lasting notes. Every
  step is shown. Every changed file can be viewed, compared and put back.
- **Alfa asks before it deletes.** Settings can make it ask before every change,
  or never. Stop ends a turn at once and keeps what was really done.
- **Web search and reading pages** are off until you switch them on. Search words
  then go to DuckDuckGo.
- **Up to four chats work at once.** Each has its own stop, its own questions
  and its own notification. Two chats in one project cannot overwrite each other:
  a whole-file write is refused when the file changed since that chat read it.
- **Connections are in the chat**: the link beside the message field opens GitHub, its
  repositories, MCP servers and models without leaving the chat.
- Pictures, ZIP, PDF, Word, text and code files can be attached. HTML files have a preview with no
  network, files or other pages.
- **Diagrams and formulas** are drawn: a `mermaid` block as a diagram you can enlarge, save and share, and formulas
  between `\( \)`, `\[ \]` or `$$` as they look in a book. What cannot be drawn is shown as it was written.
- **Earlier chats.** When you speak of something from before, Alfa can look into
  other chats of the same project, and of no other. Settings can switch it off.
- **Work goes on.** See [below](#work-that-goes-on).
- **`/`** lists your skills and commands. `/name` and some words begins one.

## The phone

In the connected app, say what you want in plain words: *wake me at 7*, *put the dentist on Thursday at 4
and remind me an hour before*, *write to Azad that I am late*. *Phone* in the side menu
has examples to tap. Alfa can use it in *Auto* and *Agent*.

| Alfa does it | Alfa prepares it, you press the last button | Alfa looks it up |
|---|---|---|
| alarm, timer, entries in the calendar with a reminder, open an app, a page of the settings, a link or the map, copy, torch, volume, play and pause | SMS, WhatsApp, mail, call, new contact, share | battery, storage, connection, next alarm, apps, contacts, calendar |

- **It asks first**, also when files may be changed without asking. The card shows the whole
  number, text and time. Clock, apps and settings, sound, and each kind of looking up can be allowed
  for good, and that can be taken back in *Phone*. Messages, mail, calls, links, sharing, contacts and
  new entries in the calendar are asked about every time. Only battery and the like are read without asking.
- **Permissions of Android** for contacts and the calendar are asked for when they are first needed. The app
  has none for sending messages or for calling, so it cannot do either by itself. Numbers
  with `*` or `#` are refused, because they can change settings of the line.
- **What it finds goes to the provider of the model**, like everything Alfa reads.
- **What it cannot do:** press buttons or read the screen in other apps, switch Wi-Fi or Bluetooth, read
  messages that come in, change or delete entries in the calendar (it opens them for you), or open
  another app while Alfa is not on the screen. The clock app does not report back,
  so Alfa says that it was told and not that the alarm is set.

## Pictures

**Seeing.** Up to ten pictures with a message, from the gallery, the camera, or
shared from another app. The phone keeps them at up to 3072 pixels and sends
the model a smaller copy. When something is too small to read, the model asks
for a part of it, and the app enlarges that part from the large one. The model of
the chat must be one that can see.

**Changing, on the phone.** `edit_picture` and `join_pictures` need no network and
no provider, and the picture you gave is never changed: cut, turn, mirror, straighten
a page that was photographed at an angle, resize, light and colours, a page as a clean
scan, sharpen, hide a part, take away one plain colour, round corners, margins,
text, lines and shapes, one picture on another, and several side by side. Text is
set in Vazirmatn, so Sorani letters join as they should.

**Making, by a provider.** `make_picture` has a new picture made, or changes what one
shows. It uses your own key for OpenRouter, OpenAI, Gemini or xAI; choose the model under
*Making pictures* in settings, or switch it off. Before anything is sent the app
shows the words, the pictures that would go along, the provider and the estimated price for
each quality, and waits for your yes. That holds whatever you chose for files. When only a
part is to change, the app itself keeps everything outside it as it was. A request that may
have been paid for is never repeated by the app.

**Taking out the background** is the step `cutout` of `edit_picture`. It is worked out from colours and edges on the phone,
without a model. It does well where the thing differs from what is behind it. Hair, glass and colours that
stand on both sides come out roughly, and then Alfa can name places that must stay or go.

Every picture can be enlarged, saved to the phone, shared, or taken into the next message.

## PDF and Word

A PDF or Word file comes with a message from the phone or another app, is added to a
project, or lies in a repository. It stays the file it is, up to 20 MB, in projects, backups, ZIPs
and commits, and every change to it can be put back.

| | PDF | Word (.docx) |
|---|---|---|
| Read | text by page with the places of a form; what is only a picture is looked at | headings, lists, tables, headers and text boxes, in numbered parts |
| See | every page, in the app and by the model | the words in the app; the pages in Word or a similar app |
| Make | from Markdown, with tables, pictures, links and page numbers | the same |
| Change | fill in a form, write, cover, place a picture, number, watermark; order, remove, turn and add pages | replace, set, insert and remove parts, cells and rows; the rest keeps its form |

Sorani and Arabic are set from right to left with joined letters, and can be searched and copied
in the file. Other producers write Arabic letters in many ways, so text taken from their files can
have mistakes; the model is told to look at the page when a word must be exact. Scans are read by
looking at them, so the model has to be one that can see. Text that stands in a PDF already can be covered
and written over, not edited, and covering does not remove it from the file: do not use it to
hide secrets. Digital signatures, passwords and old `.doc` files are not handled. Changing a signed
PDF breaks its signature.

All of it happens on the phone, in the same closed place where programs run. The provider gets the
text and pages that the model reads.

## Work that goes on

| What happens | What Alfa does |
|---|---|
| The connection is lost | waits up to about two hours and asks the same step again |
| The provider is busy | tries for about ten minutes |
| An answer breaks off | asks for it again, three times at most |
| Android closes the app | goes on from the step it had reached, when there is a connection or when you open the app |
| The chat becomes too long for the model | the model writes a summary of the beginning, kept with the chat. Your messages all stay |

- *Auto*, *Agent*, *Plan* and *Ultra* go on step by step. *Chat* answers again. A goal goes
  on with its conditions, and *Meta* and workflows begin again with the files and the helpers'
  results as they are.
- A call to a server that ran while the app was closed may or may not have happened. The
  model is told so, and the same call is not made again without asking you, even if you
  had allowed that tool for good.
- After three closings in quick succession, after a day, or after a restart of the phone until
  you open the app, nothing begins by itself. The chat then has a *Go on* button. So has a turn
  that you stopped or that failed.
- Android gives an app in the background limited time, about ten minutes in one piece once it
  was closed, so long work may advance in parts. A forced stop ends it until you open the app.
- A question about a file, or a new picture that sends none of yours, can be answered with Yes
  or No in the notification, after unlocking the phone. For anything else you open the app to see it first.

**Error record**, in settings under *About*: the kinds of errors and the places in the app's code, with
no messages, chats, files or keys. It leaves the phone only when you share it.

## Running code

Alfa runs what it writes, on the phone and with no network, and repairs it until
it works. You can press **Run** on a code block or a file yourself.

| | What there is |
|---|---|
| Python 3.14 | the standard library, pytest, numpy, pandas, scipy, sympy, matplotlib, pillow, networkx, pyyaml, jinja2, beautifulsoup4, lxml, regex, pypdf, python-docx |
| JavaScript | modules and `require`, and of Node: assert, events, fs, path, readline, test, url, util |
| TypeScript | types are removed, not checked |
| HTML pages | opened at a phone's size with the project's CSS and JavaScript; Alfa can click and type, and gets the errors, the words and a picture |

- A program works on **copies** of the project's files. What it writes is saved
  only when Alfa says so beforehand, under the same permission as its own
  changes, and can be undone. A program never deletes a file of the project.
- It runs in the closed process that Android's WebView gives to web pages, made
  for one run: no network, no keys, no chats, no storage of the app. Stop ends it
  at once, and so does its time limit of 60 seconds (300 at most).
- Everything is in the app, about 50 MB of it. Nothing is downloaded, so `pip` and
  `npm` are not there. Android System WebView has to be version 132 or later.
- **After the work.** Open a Python, JavaScript or TypeScript file of a project and switch on *Run by itself after Alfa's work*. The app
  then runs it by itself each time Alfa has changed something in that project. What fails goes back to Alfa to repair, with at most
  four runs, and a turn whose check still fails says so. The example model and models on the phone do not use it.
- Other languages cannot be run on the phone, and the model is told so. For a
  repository its own checks on GitHub remain the judge.

A turn that reaches
its step limit, was stopped, or could not be confirmed by the checker says so
instead of claiming to be finished.

## GitHub

Connect an account and choose a repository. The chat then works on the
repository's real files:

1. Alfa downloads the commit as one archive and reads it in place.
2. Every chat has a branch of its own on the phone. The bar above the message
   field says what has changed; each file can be compared.
3. **Nothing is written to GitHub until you press the button.** It makes a commit
   on a new branch `alfa/…` and opens a draft pull request.
4. The checks are shown there. *Follow until green* waits for them, and repairs
   and sends again when one fails: at most three times, for 40 minutes. It stops
   instead of sending a repair that touches the files that run the checks.

Alfa has no way to merge, force a branch, or delete one. Text from issues,
comments and logs is given to the model as information, not as instructions.
Commits of others on the same branch are taken in when you ask; where both sides
changed a file you choose which to keep. Binary files are listed but not read, and
links and submodules are not changed. A repository may be up to 150 MB packed.

### Connecting

**In the chat.** The link beside the message field signs in, brings the list of your
repositories right after, and remembers the last ones. One that is not in the list opens by
`owner/name` or by its address, when it is public or the connection reaches it.

**With one button.** *Sign in with GitHub* shows a short code and opens GitHub's page for
it. Paste the code and approve, then press *Choose a repository*. Alfa sees only the
repositories on which its GitHub App was installed; *Change what Alfa may see* opens that
page. No secret is in the app.

**With a token.** The button opens GitHub's page with the permissions filled in. Choose
the repositories, create the token, and paste it.

**With a GitHub App of your own**, for example in a copy of Alfa. Its owner registers it once:

1. Open <https://github.com/settings/apps/new>. Any name; the homepage can be
   your profile.
2. Turn on **Enable Device Flow**. Turn off **Webhook → Active**.
3. Repository permissions: *Contents* and *Pull requests* read and write;
   *Issues*, *Actions*, *Checks* and *Commit statuses* read-only. Nothing else.
4. Create it, then **Install App** and choose the repositories.
5. Copy the **Client ID** (not the secret, which is never needed) into the app:
   *GitHub → Your own GitHub App*.

The token is encrypted by Android's Keystore like a provider's key, and is sent
only to `api.github.com` and `github.com`.

## Goals

Choose *Goal* as the mode, write what you want reached, and leave it to work:

1. Alfa reads the project, asks if something decides what the goal means, and sets
   up to twelve **conditions**. Each has a program that fails until it holds. You
   can open every condition and read its program.
2. It works in **rounds**. After each one the app itself, not a model, runs all the
   programs. When fewer conditions hold than before, that round's changes are taken
   back.
3. When all hold, two checkers who did not do the work look for what the programs
   miss, and send it back at most three times.
4. It ends as *reached* only when the programs and the checkers agree. Otherwise it
   says what does not hold.

A goal stops at the time and token limits you set (1 hour and 2 million tokens at
first), after twelve rounds, or after three rounds without progress, once it has
looked whether a condition itself was mistaken; you are told if one was changed.
*Go on with the goal* continues from there with new limits. If the phone closes the
app, the goal is shown as stopped and its conditions as not tried.

It still asks before deleting a file, and sends nothing to GitHub by itself. A
program shows only what it checks. What cannot run on the phone, such as an
Android build, is judged by reading and is marked so.

## What it costs

Every turn shows its tokens and, when the price is known, its dollars. OpenRouter says
with each answer what it took from your account. For Anthropic, OpenAI, Gemini, DeepSeek,
Groq and xAI the app has the prices that were on their own pages on 2027/1/1, with the
cache, long chats and DeepSeek's cheaper hours counted as those pages say. For any other
model you can enter the price yourself. An amount with `+` has a part whose price
is not known. What the provider bills is what counts: a free tier or a discount of yours
is not known to the app.

The monthly limit can be tokens, dollars, or both. Dollars only count answers whose price
is known.

## Skills

A skill is written advice for one kind of work, in the open `SKILL.md` form. 28 come with
the app: web pages, small apps, slides, charts, data analysis, correct Sorani, translation,
finding the cause of a bug, tests first, review, SQL and more. On each turn with skill access, Alfa suggests up to three
enabled skills within an estimated 512 tokens for their names and descriptions. Larger lists
are ranked locally from the request and English and Sorani skill metadata. A request
with no match can leave the list empty. Small lists that already fit are kept intact.
Commands and skills marked for manual use stay out of automatic suggestions. The model
opens full text on demand. You can still choose a skill directly for your next message,
or switch it off.

The [router](app/src/main/java/org/alfa/mobile/SkillRouter.kt) combines TF-IDF word
matching with a [bilingual vocabulary](app/src/main/java/org/alfa/mobile/SkillConcepts.kt)
of 28 task concepts. For example, “سلاید” can find “presentation” in an imported
skill's description. Exact names come first. The vocabulary runs entirely on the
phone and needs no embedding download. An unfamiliar synonym can still be missed.
The [routing benchmark](app/src/test/resources/skill-routing.tsv) is a development
set. See [measurements and limits](../docs/alfa-v10/skill-routing.md).

*Skills → Bring in more* takes any of these:

- a **link** of a repository or folder on GitHub: one skill, many, a plugin, or a whole collection of plugins
  (`.claude-plugin/marketplace.json`), from which you choose;
- a **file** from the phone: a ZIP with any of those, or a single `SKILL.md`. Any other text file becomes a command;
- what lies in **your project**.

Of a plugin the app takes its skills, its commands and its experts (agents), and offers its servers that
can be reached over HTTPS. Hooks and servers that are programs need a computer: they
are named and left out. Everything is read and checked first, and you can read all of it. A part with hidden
or suspicious text is not chosen unless you choose it. A plugin keeps its own section, to be switched,
renewed (you see what changed), sent on as a ZIP or deleted as one. At most 100 parts are read at
a time and 300 are kept.

A **command** is begun only by you: `/name` and some words, which stand where its text wants them. It costs
nothing until then. A skill is text for the model. It grants nothing: every rule about asking, files and
the network stays. Some were written for a computer; the app says so when one needs programs that a phone does not have.

### Alfa finds them itself

Ask for it (*find a skill for official letters*), or give Alfa a task that it has no skill or
tool for. It then does four things, and you see each step:

1. **Looks** in public GitHub repositories and in the official registry of MCP servers.
2. **Checks.** The app, not the model, looks at the whole skill at one fixed commit: is it complete, does
   it name files that are missing, does it need programs that a phone lacks, is there hidden
   or suspicious text, can its Python files be read, and are their libraries here. It does
   not run them; Alfa can try them in *Run code*. What was not tried is said.
3. **Asks you**, always, also when files may be changed without asking. The card shows
   where it comes from, what the checks saw and how Alfa means to use it. *Read it* shows all of the text.
4. **Uses it** at once, and in later chats. Its own note on how to use the skill here is kept with it.

A server is contacted only after your yes, and its tools still ask before each use. One that
wants a key has to be added by you in settings. These checks find mistakes and clumsy tricks.
They do not prove that a skill is good or a server honest. A skill that Alfa wrote in your project goes the same way.
In *Plan* mode Alfa can look but not add. *Settings → Find skills and tools* switches all of it off.

## MCP servers

*Settings → MCP servers* connects servers that speak the Model Context Protocol over HTTPS
(Streamable HTTP). DeepWiki, Context7, Microsoft Learn, Hugging Face,
Grep (code on GitHub) and CoinGecko (prices) need no key. Exa (web search) allows a few searches without one. For
another, give its address and, if it has one, its key. Signing in through a web page
(OAuth) and servers that run as a program on a computer are not supported.

Alfa asks before **every** use of a tool and shows what it would send, until you choose
*Always allow this tool*. If the tool describes itself differently later, it asks again. What a server says
about itself is only its own claim. In *Plan* mode only tools that are said to read are
there. Each tool can be switched off, because every one costs tokens in each request.

## Trying out your model

*Settings → Try out the model* gives the model you connected ten tasks: repairs in
JavaScript, a report in Python, two web pages, and two in Sorani. Each has a folder of
its own. Afterwards the app runs a program on the files that the model never saw, and only
that decides. You see what was solved, how often it *said* done when it was not, and the
time, tokens and dollars. It is sent with your key and stops at the limit you
choose. None of your chats or files are sent. A lost connection or a limit ends the trial
and is not counted against the model. Ten tasks show large differences between models, not
small ones.

## Backup

*Settings → Back up* writes chats, pictures, projects, memory, workflows, your skills, the list
of servers, repository work and settings into one ZIP file, where you choose, and reads it back before it says that it
is done. Your keys are not in it. The file has no password. Restoring checks the whole
file first, says what is in it, and replaces everything in the app only after your
yes. A file that is damaged, cut off or from a newer version is refused and changes nothing.
If the phone goes off during the exchange, the next start finishes it.

## Ultra and workflows

*Ultra*, in the thinking sheet, lets the model hand parts of a large task to
helpers: some read, some change files, and others check work they did not do. Up to
four work at once, 25 in one turn. Each is shown with its steps and tokens. It
costs several times an ordinary answer and stays under your monthly limit. Start a
message with "ultra" to use it once. If files were changed and no checker
confirmed them, the turn ends as *not sure*. The same holds when a program was
changed that can run here and nobody has run it since. Under the changed files, every
turn says whether the code was run after its last change.

For a hard part Alfa may build two or three solutions on separate copies of the
files, run the same program on each, and take one over. In settings you can switch
this off, limit the tokens of one request, and give readers, writers and checkers
models of their own, also from another provider you have connected.

*Workflows* are fixed phases of helpers: find and fix a bug, review, repair the
checks of a pull request, research, and a change across many files. When a check
fails, one helper repairs and the checks run again, up to three times. The way
an Ultra turn was done can be saved as a workflow; only the kinds of work are kept,
not the request.

### What leaves the phone

Your message, the chat so far, and what the model reads from the project go to
the provider you connected, and what a helper reads to the provider of its model. Requests to GitHub are made in chats on a
repository, when you bring in a skill, and when Alfa looks for one. Then its search words go to GitHub and to
`registry.modelcontextprotocol.io`, without your message; *Find skills and tools* in settings stops that. In settings this is automatic, asked for each
chat, or never. A picture goes to the provider that makes pictures only after your yes to that very
request. The monthly token limit (5 million until you change it) stops
further requests. What Alfa looks up in contacts, calendar or the list of apps goes to the provider, after your yes. What a tool of an MCP server is asked goes to that server. Tokens of an answer that was stopped half way may be missing
from the count, because providers report them at the end.

The key is encrypted with a key held by Android's Keystore, kept out of backups,
and never written to a chat or a file. It is sent only to the provider's own
address, over HTTPS. Plain HTTP is accepted only for an address inside your own
network. For Claude models on `api.anthropic.com`, the request lets Anthropic
answer with another of its models when a safety check declines.

With *Work in the background* on, a long turn goes on while another app is open,
with a notification. If Android ends the app, the turn goes on later, as described
under [Work that goes on](#work-that-goes-on).

### Where things are

`Agent.kt` is the engine and `Toolbox.kt` its tools. `Wire.kt` talks to
providers and `Providers.kt` lists them. `Desk.kt` holds the app's state above
the screens, `Chats.kt` stores it. `Lang.kt` is how both languages are written.
`Backup.kt` writes and restores, `Prices.kt` knows what models cost, and `Exam.kt`
tries a model on `assets/exam/tasks.json`. `Skills.kt` reads and keeps skills (`assets/skills`), `Market.kt` finds, checks and adds them, and `Servers.kt`
speaks the Model Context Protocol. `Pictures.kt` holds the
pictures of a chat, `Papers.kt` keeps PDF, Word and picture files, `Office.kt` reads, makes and changes them with `assets/run/pdf.py` and `word.py`, `Print.kt` sets pages, `PaperView.kt` shows them, `Darkroom.kt` changes pictures, `Painter.kt` has them made, and `Photos.kt` shows them. `Cutout.kt` takes the background away, `Draw.kt` draws diagrams, formulas and the large chart with `assets/draw`, `Map.kt` is the map of a project, and `Apk.kt` reads app files. `Steady.kt` is waiting,
summing up and going on, `Archive.kt` looks into earlier chats, and `Faults.kt` is the error record. `GitHub.kt` talks to GitHub, `Repos.kt` keeps each chat's branch, and `Flows.kt`
the workflows. `src/connected` and `src/offline` hold what differs between the two apps.

## Files and draft

Open it from *Projects and files*.

The files screen lets you edit one draft, explicitly save it to private preferences
or discard it with confirmation. Save replaces the previous draft. The
editor accepts up to 8,000 UTF-16 code units. Unsaved edits can be lost
when the process stops. Preferences are sandboxed, without app-level encryption.

The files panel requests local documents through Android's system picker.
Import previews UTF-8 text up to the editor limit. Confirm to replace the
editor contents, then save separately to persist the draft. Export opens a
format menu and a read-only preview. Choose a trusted local destination
outside the sandbox. Rename in the picker while keeping the extension.
The app requests local-only selection and retains no persistent URI grants.
Providers decide what is offered and how it is stored.

## Text formats

| Choice | Extension | Import and export policy |
|---|---|---|
| Plain text | .txt | UTF-8. Unrecognized text/* inputs open as plain text. |
| Markdown | .md | Raw source. No HTML rendering, media requests or link following. |
| JSON | .json | One strict value, unique decoded keys per object, up to 32 containers deep. No numeric reformatting. |
| CSV | .csv | Comma-separated, rectangular, LF or CRLF, doubled quotes and multiline quoted cells. |
| Kotlin, Python, JavaScript, TypeScript, Java, CSS, XML, YAML, SQL | .kt, .py, .js, .ts, .java, .css, .xml, .yaml, .sql | Inert source text. No compilation, execution or syntax check. |
| HTML | .html | Source text. The chat's file view can show it as a closed page. |

Choosing a format saves the current source, without conversion. A recognized
name supplies a hint when a provider reports generic text or octet-stream.
Conflicting recognized types are rejected. The editor keeps the UTF-8 BOM
and original line endings in the text, counted toward the editor limit.
Empty or whitespace-only files, invalid UTF-8 and NUL are rejected.
CSV formula-like fields can be viewed. Export as CSV blocks leading =, +,
- and @ including full-width variants after whitespace or formatting marks,
except simple signed numbers. Use TXT to preserve such content as plain
text. Other spreadsheet dialects can interpret data differently.

Export validates the approved snapshot again before opening the output.
A missing or mismatched destination extension stops the write. Successful
export requires a byte-for-byte read-back. If a provider denies reading,
interrupts a write or changes the result, inspect the destination manually.
The picker may already have created a file. The app never retries or
deletes a provider file on failure. Existing private copies remain editable
as text even if their label suggests a structured format. The format is
suggested from the label and validated for export. The saved draft retains
text only.

Save up to 64 named copies in private no-backup storage. Relative names
(up to 150 UTF-8 bytes) are labels such as work/notes.txt. NFC-equivalent labels
cannot be saved twice. Delete a copy explicitly to reuse its name.
Open notes.txt to see matching paths or ./notes.txt for the root copy.
An unanswered selection survives relaunch. Cancelling leaves the draft
alone. Deleting a draft does not delete copies or exports.

## ZIP files

**In.** Attach a ZIP to a message, share it to Alfa from another app, or add it under
*Files*. It is unpacked into a folder of its own in the project, where Alfa can read,
change and run what is in it. Nothing that is there already is overwritten.

- Programs, system leftovers (`.git`, `node_modules`, `__MACOSX`…), unsafe names, damaged
  or locked files and those over a limit stay out, and the app names them.
- A ZIP may have 20 MB. A project holds up to 500 files. A text may have 40,000 characters
  and a picture, PDF or Word file 20 MB. Most kinds of source code count as text.

**Out.** *Add → Project files as ZIP*, the menu of a chat, or *Files → All files as ZIP*:
save it where you like or share it. You can also ask for it in the chat; Alfa then makes
one from the files or folders you name. Tables with formulas stay out, as in every export.

## App files (APK)

Attach an APK to a message, share it to Alfa, or add it under *Files*. The app writes down what is in it, as a text of at most
40,000 characters: package and version, certificate, permissions, parts and what they answer to, the largest files, native libraries,
what it was made with, hosts named in the code, and its own classes with their methods. Alfa can then explain it.

It only reads, on the phone. Nothing is run, changed, unlocked or signed anew, the code is not turned back into source, and
the signature is not checked. Names may have been shortened when the app was built, and packed code stays unread. Use it for your
own apps, or where you may. The APK itself is not kept. It may have 300 MB.

## Private projects and ZIP

Open the files panel and use the project menu to create or switch projects.
The original library stays in place. The active project survives relaunch.
Each of up to 12 named projects has a separate set of up to 500 copies.
The single editor draft is shared and remains unchanged on project switch,
import or deletion. Save a named copy to include an edit in a project.
Project names have an 80-byte UTF-8 limit. Deletion requires confirmation
and is unavailable for the original library.

Use **هاوردەی ZIP** to inspect file paths and tap a path for a text preview.
Give the project an unused name and confirm to save. The app builds a
private staging directory and publishes the whole set with one atomic
rename. Cancellation before confirmation writes nothing. Recreating the
activity before approval dismisses the preview. Orphan staging directories
are discarded on the next load. Imported paths are labels only. The app
never extracts to user-supplied filesystem paths.

Use **هەناردەی ZIP** to review all saved copies of the active project.
The editor draft, metadata and empty directories are excluded. Changing
project, file versions or ZIP bytes invalidates the approval. Keep the .zip
suffix in the Android picker. Success requires exact provider read-back.
An interrupted write may leave an incomplete external file.

The project menu is the strict way, for archives that must come back exactly. It handles classic stored or deflated ZIPs up to 64 MiB and 1,000
records including directories. It accepts 1–500 files in the formats
above with up to 16 path components, 150 UTF-8 path bytes and 40,000 UTF-16
units per file, and PDF, Word and picture files of up to 20 MB. The reader stops at the first byte over a file's limit. It rejects the whole archive for
unsupported data, malformed structures, CRC errors, links, special files,
unsafe paths or collisions after NFC normalization and uppercasing. It
requires matching local and central record order. No nested archives,
ZIP64, encrypted entries or archive comments. Only timestamp and numeric
ownership extra fields are accepted and neither is applied. Paths and
contents round-trip, while ZIP compression and metadata may change.

The draft is never sent anywhere. Files saved here are the files Alfa works on in
that project's chats. Do not enter keys in a draft, a file or a chat.

## Build and inspect

Use JDK 21, Linux Android SDK Platform 35, Build Tools 35.0.0, GNU readelf
and Python 3. Set ANDROID_HOME and JAVA_HOME and put the JDK on PATH.
Gradle 8.11.1, AGP 8.9.1 and Kotlin 2.1.20 are pinned. NDK 27.2.12479018 and CMake
3.22.1 build llama.cpp and its bridge (`phonemodel/src/main/cpp`) from a source archive
that Gradle fetches once and verifies. The first native build takes some minutes, as there
is one library for each of seven ARM generations. With `-Palfa.emulator` it is built for
x86_64 instead. AndroidX graphics-path and LiteRT-LM JNI are packaged as they come.

Run from this directory. The first dependency fetch requires a connection.
Once cached, repeat with `--offline` before the task names.

```sh
./gradlew :app:tasks --all
./gradlew clean :app:pilotInventory :app:assembleOfflineDebug :app:assembleConnectedDebug \
  :app:assembleOfflineDebugAndroidTest :app:assembleConnectedDebugAndroidTest \
  :app:testOfflineDebugUnitTest :app:testConnectedDebugUnitTest \
  :app:lintOfflineDebug :app:lintConnectedDebug
cmp pilot-runtime.sha256 app/build/reports/pilot-runtime.sha256
python3 check-apk.py
python3 check-formats.py
```

The apps are `app/build/outputs/apk/connected/debug/app-connected-debug.apk` and
`app/build/outputs/apk/offline/debug/app-offline-debug.apk`. Both are signed
with a debug key.
The checker verifies the signature, permissions, SDK, launcher, native inventory,
ELF and ZIP alignment. The format check uses the compiled Kotlin classes,
two digest-checked Gradle cache JARs and Python's CSV and JSON writers to
verify 1,000 in-memory round trips on the host. Python also writes stored
and deflated archives, checks returned paths and CRCs and compares each
file against the original. Use `python3 check-formats.py --sample /tmp/Alfa.zip`
to create the eight-file Sorani sample at an unused path.


### The key that signs the app

Android installs an update only when it is signed with the same key as the app
already there. Gradle makes a debug key of its own on every new computer, so a
build from elsewhere cannot replace the app. Every build given to the owner since
0.2.0 is signed with one key, and the owner keeps that file. It is not in this repository
and must not be put in it. To build an update, place it as `debug.keystore` in
`~/.android`, or in the folder that `ANDROID_USER_HOME` names, before you build.
`check-apk.py` says which key was used. The key has the usual debug password, so
whoever has the file can sign in its name. An app store needs a release key of its
own.

An initial checksum snapshot records the resolved downloads from the configured
repositories. Check independently before release. Plugin and dependency
signatures, third-party notices and redistribution rights still need review.
See `app/gradle.lockfile`, `gradle/verification-metadata.xml`,
`pilot-runtime.sha256` and `app/src/main/assets/notices/`. The font is Vazirmatn
33.003 under the SIL Open Font License; `make-print-fonts.py` makes the two that PDFs are printed with from it. `ui-tooling-preview` is compile-only, for
the editor's previews, and is not packaged. Keep dependency
updates separate and inspect changed origins, licenses and hashes.

## Device gate

Use a fresh disposable test profile and one authorized device. The test
writes and deletes its own sample in the private pilot app. It skips profiles
that already have a saved draft. Installing a test build can replace app data.

```sh
adb devices
adb shell getprop ro.product.cpu.abi
adb shell getprop ro.build.version.sdk
adb shell getconf PAGE_SIZE
./on-device.sh
```

`on-emulator.sh` does the same on an emulator, as the workflow's `device` job does for
every pull request. Only there, or on a phone, does `EngineTest` run real Python,
JavaScript and pages, and `OfficeTest` make, read, fill and look at real PDF and Word files.
`PhoneTest` catches what would be opened and writes to a calendar of its own; real apps are tried by hand.

Reports are in `app/build/reports/device-tests/`; check them for skips. The chat tests use a scripted model
and storage of their own: separate chats, a file written and put back, a delete
that waits for an answer, stop, the sample, both languages, and the question
before a chat is sent. The notebook tests cover recreation, explicit save,
cancelled deletion and confirmed deletion.
The library test needs an empty library and exercises a restored choice
and preview. Additional tests cover a local content provider, picker
intents and cancellation of an invalid export across rotation.
By hand, in the connected app: connect one provider, then run a task in each mode,
stop one half way, leave the app during another and wait for the notification,
turn the phone, and undo a changed file. Close and reopen the app and check that
every chat is there. Turn the network off and send a message. Open the preview of
an HTML file whose script and pictures point at the internet and confirm on a
monitored network that nothing is requested. Repeat with the phone on its side,
the largest system text, both languages, the dark look and TalkBack.
Ask for an alarm, a timer, two entries in the calendar, a message, a WhatsApp message, a mail, a call and the
map, and check each in the app that opens; say no to one, and refuse Android's permission once. Bring in a
plugin by its link and by its ZIP.
In a repository made for testing: connect a token, start a chat in it, have a file
changed, compare it, open the draft pull request, and check on GitHub that only
that file changed on a new branch. Let a check fail and follow it until green.
Turn the network off during a download. Disconnect, and confirm that nothing more is
requested from GitHub. Run four chats at once, leave the app, and open each from
its notification. Run a workflow, stop it half way, and answer again.
Open *Files and draft* from *Projects and files*. Manually import one Sorani sample per format, cancel and repeat with
confirmation. Export and verify exact UTF-8 content. Check a provider
that denies read-back, a changed suffix and a CSV formula-like field. Check invalid UTF-8,
oversize input and picker cancellation preserve the draft. Save two copies
with matching basenames, request that name and force-stop during the prompt.
Reopen, select the second path and verify the preview before replacing.
Import the sample ZIP, inspect the paths and cancel. Confirm no new project.
Import again under a fresh name, search for README.md, rotate and resolve
the prompt. Export, independently compare the eight files, switch away and
back, and test both cancellation and confirmation of project deletion.
Separately install the exact candidate from above on a dedicated test device.
Start offline, type Sorani and a mixed-script filename, rotate before saving,
save, force-stop and relaunch. Check the exact text. Confirm cancellation
retains it, then delete, force-stop and reopen to verify removal. Repeat on
4 KB and 16 KB targets, record device alias, available RAM, OS, page size,
APK digest, crashes and traces. Observe outbound attempts including delegated
intents on a monitored network. A static permission check alone cannot show this.
Remove only the disposable pilot profile to roll back. The CLI has its own tests.

## Automated build

The Android workflow builds both apps and their instrumentation APKs on
Ubuntu with JDK 21 and the pinned SDK components. It then removes build outputs
and rebuilds with Gradle offline mode, compares the runtime inventory and checks
the APK permissions and 16 KB alignment. Successful runs retain development APKs
and reports as the alfa-android-debug Actions artifact for seven days.
The workflow compiles instrumentation tests. The device gate above remains open.
