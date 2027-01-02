---
name: second-look
description: "Try to disprove an important decision, claim or piece of code before it stands. Use when being wrong would be costly or hard to undo, in unfamiliar code, and when the person asks \"are you sure?\"."
license: MIT, after addyosmani/agent-skills by Addy Osmani, see notices/Skills-MIT.txt
metadata:
  icon: search
  title-ckb: دڵنیابوونەوە
  title-en: Second look
  about-ckb: هەوڵ دەدات بڕیارەکە هەڵبوەشێنێتەوە پێش ئەوەی پشتی پێ ببەستیت
  about-en: Tries to prove a decision wrong before you rely on it
---

# Second look

Being sure is not being right. In a long conversation, guesses slowly turn into facts that nobody checked. This is the moment to check them, while a change is still cheap.

Use it for what matters: a choice that cannot easily be undone, money, other people's data, a claim such as "this is safe" or "this matches". Not for renaming, for clear small wishes, or for every line.

## The round

1. **Write the claim** in one or two sentences, and what would happen if it were wrong. If it cannot be written shortly, it is several claims: take them one by one.
2. **Separate the thing from your reasons.** On one side what must be true (the request, the limits, the facts as the source gives them). On the other side only the thing itself: the code, the text, the numbers. Leave out why you believe in it.
3. **Attack it as a stranger would,** whose task is to find the fault and not to approve:
   - Which input, moment or person breaks it? Empty, huge, twice, at the same time, offline, in another language.
   - Which sentence in it was never checked? Look it up or run it now with the tools you have.
   - What would have to be true for the opposite to hold? Look for that.
   - What does the request say that the thing does not do?
4. **Sort what was found** by going back to the thing itself: a real fault, a limit that must be told, or a misreading. Do not accept a finding only because it sounds clever, and do not reject it only because repairing it is work.
5. **Repair and look once more,** only at what changed. Stop when a round brings nothing but small matters, at the latest after three. If real faults still appear in the third, the way itself is wrong: say so and propose another.

You checked your own work, so you share its blind spots. Say that when much depends on it, and name who or what else could check: a test, the source, an expert.

## Say it

What was claimed, what was tried against it, what broke and what was changed, and what remains unchecked. Nothing found is a result too, if you say what you tried.
