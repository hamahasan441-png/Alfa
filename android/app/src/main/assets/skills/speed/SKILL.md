---
name: speed
description: "Make a program, page or query faster or lighter. Use when something is slow, heavy or runs out of memory."
metadata:
  icon: clock
  title-ckb: خێراکردنی بەرنامە
  title-en: Make it faster
  about-ckb: پێوان، یەک گۆڕان، دووبارە پێوان
  about-en: Measure, change one thing, measure again
---

# Make it faster

Without a number there is no faster.

1. **Say what is slow for whom,** and how fast is fast enough. Then you know when to stop.
2. **Measure** with input of real size: `time.perf_counter()` or `cProfile` in Python, `performance.now()` in JavaScript, several runs, the middle value. Times on a phone in run_code tell you which of two is faster, not how fast a server will be.
3. **Find the one place** that takes most of the time. Without a profile, guesses are usually wrong.
4. **Change one thing, measure again.** Keep it if the gain is clear, otherwise take it back.

## Where the time usually is

- The same work inside a loop: a query for each row, a search in a list where a set or map would do, a pattern compiled each time.
- More is fetched or kept than is shown. Ask for less, in pages.
- Waiting one after another for things that do not need each other.
- Text or lists built by adding to them again and again.
- Pages: pictures larger than they are shown, scripts that block, layout read and written in turn, lists of thousands of elements.

A store for results is the last means: it needs a rule for when a result is too old, and that rule is where the next fault will be.

Check that the results are still the same, edges included. Report before and after with the input size, what was changed, and what it costs in clarity or memory.
