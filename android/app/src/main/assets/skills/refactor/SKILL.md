---
name: refactor
description: "Refactor, simplify or split code without changing what it does. Use when code is hard to read, repeated or too long."
metadata:
  icon: edit
  title-ckb: ڕێکخستنەوەی کۆد
  title-en: Tidy up code
  about-ckb: کۆدەکە سادەتر دەکات بێ گۆڕینی کارەکەی
  about-en: Simpler code that does the same
---

# Tidy up code

The behaviour stays exactly the same. If you find a fault on the way, report it and leave it; do not mix the two.

1. **Hold on to the behaviour.** Run the tests that exist. If there are none for the part you change, write a few that record what it does now, strange things included.
2. **Name the actual trouble** in one sentence: "three functions each work out the price in their own way". Without one there is nothing to do.
3. **One step at a time,** tests after each: rename, take out a function, join doubles, turn nested conditions into early returns, delete what nobody calls. search_files shows whether nobody does.
4. **Stop early.** Done means the named trouble is gone.

## What helps

- Names that say what a thing is in the person's own field.
- One place for each rule. But two pieces that only look alike, and change for different reasons, stay apart.
- Data that cannot hold an impossible state, in place of checks everywhere.
- Fewer levels. A function that only passes its arguments on can go.

## What does not

- A new layer, interface or setting for a need nobody has yet.
- Clever short forms. Fewer lines is not the aim; less to keep in mind is.
- Comments that repeat the code. Keep the ones that say why.
- Style changes in lines that had nothing to do with it.

Report: what was hard before, what is simpler now, and that the tests pass, or that there were none that could run here.
