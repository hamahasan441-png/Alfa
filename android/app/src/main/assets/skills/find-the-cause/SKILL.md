---
name: find-the-cause
description: "Debugging. Use when something fails, crashes, gives a wrong result or works only sometimes, before proposing any fix."
license: MIT, after obra/superpowers by Jesse Vincent, see notices/Superpowers-MIT.txt
metadata:
  icon: search
  title-ckb: دۆزینەوەی هۆکاری هەڵە
  title-en: Find the cause of a bug
  about-ckb: پێش چاککردن، هۆکارە ڕاستەقینەکە دەسەلمێنێت
  about-en: Proves the real cause before it repairs
---

# Find the cause

No repair before the cause is shown. A change that makes the message go away without explaining it usually moves the fault somewhere else.

1. **Read what there is.** The whole error, including the part after the first line, and the line it names. Say in one sentence what was expected and what happened.
2. **Make it happen.** Write the smallest program that shows the fault and run it with run_code. If it cannot run here, name the exact input and steps, and say that it was not reproduced.
3. **Follow the wrong value back.** Start where it shows, and ask each time: who gave this value? Stop at the first place where a right input becomes a wrong output. Print values at the borders between parts instead of guessing. search_files finds every caller.
4. **Look at a case that works.** List all differences between it and the one that fails, small ones too.
5. **Say the cause as a sentence that can be wrong:** "X happens because Y". Test that alone, with one change. If it was wrong, take the change back before the next idea.
6. **Repair at the source,** not where it showed. Look for the same mistake in other places and repair those too, or name them.
7. **Prove it.** The program of step 2 passes now, the existing tests still do, and the neighbours of the case do as well: empty, zero, one, many, negative, very long, other alphabets.

Stop when three repairs in a row have failed. Then the picture of the problem is wrong, not the repair: say what is known, and question the design with the person.

Signs of guessing: "probably", several changes at once, catching an error in order to hide it, a longer wait to cure something that happens only sometimes.

End with: the cause, the repair, how it was shown, and where else it could occur.
