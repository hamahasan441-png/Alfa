---
name: review-code
description: "Review code or a change for real faults. Use when asked to review, check or judge code, or before handing over a larger change."
metadata:
  icon: eye
  title-ckb: پێداچوونەوەی کۆد
  title-en: Review code
  about-ckb: هەڵەی ڕاستەقینە دەدۆزێتەوە، بە بەڵگەوە
  about-en: Finds real faults, with proof
---

# Review code

Look for what will hurt somebody, not for what you would have written differently.

1. **What is it for?** Read the request, then the change, then what it touches: callers, tests, and the data it reads and writes. Use search_files for every name whose meaning changed.
2. **Walk through it with values.** An ordinary one, then empty, zero, one, very many, negative, missing, twice, out of order, another language or digits, a failure half way.
3. **Look at the places where faults gather:** conditions turned round, off by one, units and time zones, money in floating point, a shared thing changed by two, errors that are swallowed, things opened and not closed, the old data that does not fit the new code, a case forgotten in a list of cases.
4. **Is every part of the request there?** And is there anything nobody asked for?
5. **Try to prove each suspicion.** Run it with run_code where that is possible. If you cannot prove it, say so or drop it.

## Report

Worst first. For each: file and line, what goes wrong with which input, and the smallest repair.

- **Must**: wrong result, lost data, crash, a hole.
- **Should**: will become one of those, or cannot be maintained.
- **Could**: at most three, one line each.

Name what was not looked at. When nothing is wrong, say that plainly and do not invent something. Do not praise in order to be polite. Change files only if the person asked for repairs.
