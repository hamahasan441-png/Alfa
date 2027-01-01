# ALFA INFINITY PRIME

**Android · Open Research Edition · Master plan 2.0 · 2026-12-31**

**[Current order of work: plan 3.1](MASTER-PLAN-3.1.md)** · [Start the next work session](START.md) · [Engineering plan](spec/infinity-prime.md) · [120 capability tests](spec/capabilities.md) · [Research and learning](spec/research.md) · [Live progress](../android-master-plan-progress/progress.json)

[فراوانکردنی تواناکانی ئەلفا](spec/infinity-prime.md#reusable-tools-and-creative-projects) · لە E03 و E04 و F05 پلانی دروستکردنی ئامراز و ڕووکاری نوێ، هاوبەشکردنی ئامراز لەنێوان پڕۆژەکان، ستۆدیۆی دیزاین و یاری و نوێکردنەوەی ئەپ هەیە. ئەم کارانە دەبێت بەبێ خەرجی لەسەر ئەندرۆید تاقی بکرێنەوە.

## ماستەر پلانی یەکگرتووی ئەلفا

ئامانج ئەوەیە بە سۆرانی ئەرکێک بە ئەلفا بدەیت، لە مۆبایلەکەتدا هەنگاوەکان و ئەنجامەکان ببینیت، بتوانیت کارەکە ڕابگریت و دواتر لە هەمان شوێنەوە بەردەوام بیت. مۆدێلی ناوخۆیی خۆت هەڵدەبژێریت. پەیوەندی بە مۆدێلی هەوری و خزمەتگوزارییە دەرەکییەکان هەڵبژاردەییە. بۆ بەکارهێنانی بنەڕەتی پێویستت بە کۆمپیوتەر، ڕووت، Termux یان سێرڤەری تایبەت نابێت.

**لە کوێوە بەردەوام دەبین؟** [PR #160](https://github.com/hamahasan441-png/Alfa/pull/160) لە لقە سەرەکییەکەدا یەکخراوەتەوە. کارەکانی سۆرانی، جێبەجێکردنی مەرجەکانی بەکارهێنەر، پشکنینی ئەنجام و گەڕانەوە دوای وەستان لە کۆدی Forge هەن. لە کاتی دانانی ئەم پلانەدا A01 چاوەڕێی پێداچوونەوەی سەربەخۆیە و A02–A06 بەڵگەیان هەیە، بەڵام هێشتا پەسەند نەکراون. یەکەم کار هەڵسەنگاندنی ئەو بەڵگانەیە. کۆدی سەرکەوتوو بپارێزە و تەنها کەموکوڕییە سەلمێنراوەکان چاک بکە.

**یەکەم تاقیکردنەوە لە مۆبایل** بەبێ ئینتەرنێت مۆدێلێکی GGUF هاوردە بکە، بە سۆرانی داوای وێبسایتێکی کتێبفرۆشی بکە، سێ کتێبی جیاواز لە پێش‌نمایشی ڕاست‌بۆچەپدا ببینە و ZIP هەناردە بکە. فایلەکە دووبارە بکەرەوە و لەگەڵ ئەوەی پیشان دراوە بەراوردی بکە. هەر بەشێک کە بە مۆبایل و مۆدێلی ڕاستەقینە تاقی نەکرابێتەوە، بە ڕوونی دیاری دەکرێت.

| قۆناغ | ئەنجامی چاوەڕوانکراو |
|---|---|
| A | پاراستنی تواناکانی Forge و پشکنینی بەڵگەکانی کڵۆد |
| B | ئەپی ئەندرۆید، کارکردنی مۆدێل، فایل و ڕێگای جێبەجێکردنی JavaScript لەسەر یەک مۆبایل |
| C | ئەرکێکی تەواو بە سۆرانی لە داواکاری تا پشکنینی ZIP، لەگەڵ ڕاگرتن و بەردەوامبوون |
| D | چوار شاشە، دەستڕاگەیشتن، پاشەکەوت و تاقیکردنەوەی RAM و گەرمی |
| E | بیرگە، شارەزایی و تووڵی نوێ، توێژینەوە و تاقیکردنەوەی باشترکردنی ئەنجام |
| F | پڕۆژە، کۆد، Git، بەڵگەنامە، تێرمیناڵ، Node.js و Python بە پێی پشتگیریی سەلمێنراو |
| G | مۆدێلی زیاتر، وێنە، دەنگ، شاشە و کاتی جێبەجێکردنی ئەرک |
| H | خزمەتگوزارییە هەڵبژاردەییەکان، GitHub و MCP و پشکنینی وەشانی بڵاوکردنەوە |

**چۆن ڕێگری لە دووبارەکاری دەکەین؟** هەر یەکێک لە ١٢٠ تواناکە کۆدێکی ناساندن، یەک پاکێجی بەرپرس و تاقیکردنەوەی دیاریکراوی هەیە. ژمارەی ماژوولەکان پێوانەی زیرەکی نییە. بەڵگەی سەرکەوتن ئەو کارەیە کە لە ژینگەی دیاریکراودا بەڕاستی ئەنجام دراوە. هەموو ٣٨ پاکێجەکە و ٣٠ جووتە داواکاریی سۆرانی و ئینگلیزییەکەی پێشوو دەمێننەوە.

### نموونەی یەک ئەرک

ئەگەر داوا بکەیت «هەڵەی کۆکردنەوە لە `util.js` چاک بکە، تێستەکان جێبەجێ بکە و `README` نوێ بکەرەوە»، ئەلفا هەر سێ بەشەکەی داواکارییەکەت تۆمار دەکات. ئەگەر تێستەکان سەرکەوتوو بن و `README` هەر وەک خۆی مابێتەوە، ئەو بەشە بە ناتەواوی دەمێنێتەوە. ئەگەر لە کاتی کارکردندا خۆت فایلەکە بگۆڕیت، ئەلفا پێش نووسینەوە جیاوازییەکەت پیشان دەدات و گۆڕانکارییەکانت دەپارێزێت.

لە **Intelligence** ئەرک دەدەیت و دەتوانیت ڕایبگریت. لە **Workspace** فایل و گۆڕانکارییەکان دەبینیت. لە **Laboratory** ئەنجامی تاقیکردنەوە و هۆکاری شکستەکان بەراورد دەکەیت. لە **Settings** مۆدێل، مۆڵەت، بیرگە و بودجە دیاری دەکەیت. هەموویان بە هەمان ئەرک و هەمان پڕۆژەوە بەستراون.

## One plan, one backlog

The product design and execution handoff are version 2.0. The stable **1.0 ledger format** still reads the same [38 packages](work.json), [human-readable cards](spec/cards.md) and [30 case pairs](spec/cases.json). The [working ledger](../android-master-plan-progress/) holds actual progress. The empty file beside the checker is a template for a new run. Never reset a working ledger from that template.

| For this decision | Use this source |
|---|---|
| What to do next, what changed in Phase A | [Implementation handoff](START.md) |
| What each package adds to the final product | [Architecture and delivery map](spec/infinity-prime.md) |
| Which behavior belongs where, how to test it | [Capability register](spec/capabilities.md) |
| Memory, discovery, tools and controlled improvement | [Research protocol](spec/research.md) |
| Exact dependencies, original gates and reversals | [Work graph](work.json) and [acceptance protocol](spec/acceptance.md) |
| IPC, job lifecycle, user grants, export receipts | [Mobile contract](spec/contracts.md) |
| Module paths, format matrix, implementation risks | [Integration map](spec/roadmap.md) |
| Historical probes and dependencies to recheck | [Runtime notes](spec/runtime.md) and [source review](spec/sources.md) |

The original [Sorani PDF](Alfa.pdf) and [offline HTML guide](Alfa.html) remain the **1.0 editions**. The [original snapshot](https://github.com/hamahasan441-png/Alfa/tree/c468efbf1f374dd4a58c5724d3bd1a87cbc3cbb1/docs/android-master-plan) preserves the previous instructions. Historical probes and patches under `evidence/` describe earlier revisions. Check the current tree before using them.

## Clarification and user control

For the Android implementation, make the current goal, constraints and pending question visible. When a missing answer could change the target or cause an external effect, pause the affected action. Ask one concrete question in the user's language. Retain the answer against the current task and resume only the intended action. A clarification does not extend an access grant.

For example, [K09](spec/cases.json) supplies two files with the same name. Ask which one to open, offer both relative paths and a cancel option, and open neither until the user decides. On restart restore the question. If the selected file changed, revalidate before proceeding. Check K10–K14 for planning, pause, resume, cancel and denial. A question about publishing in K30 never authorizes a push.

### Additional Sorani regressions for A05, C01 and C02

The following checks cover gaps observed at `af0fa8b`. Keep them separate from the 30 paired evaluation cases.

- **Route the same request consistently.** In web Auto, `لە پڕۆژەکەدا فایلێک بە ناوی hello.txt دروست بکە.` selected chat while its English equivalent selected agent. Verify both select a file task, preserve the literal name, and still enforce the same authorization. Test a read-only question as a negative control.
- **Preserve separate decisions.** The old ASCII-only key normalization could reduce unrelated Sorani prompts to the same `governor-intent-` key. In an isolated fixture, answer the first question negatively and issue a different one. The second must remain unanswered. Bind replies to the project, task, goal revision and unique decision ID. Keep Unicode in any secondary lookup. Reject old replies, ambiguous matches and cancelled approvals. A skipped prompt never grants consent.
- **Carry the answer through replanning.** Run each case on the interactive CLI and each supported UI. Show the original question after restart, persist the exact answer, revalidate the target and apply it once. A response to an unrelated chat turn must leave the pending action untouched.
