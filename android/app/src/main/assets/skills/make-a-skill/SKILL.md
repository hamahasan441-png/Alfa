---
name: make-a-skill
description: "Write a new skill for Alfa, or improve one, from a way of working that succeeded. Use when the person says \"always do it like this\" or wants to keep a procedure."
license: MIT, after obra/superpowers by Jesse Vincent, see notices/Superpowers-MIT.txt
metadata:
  icon: save
  title-ckb: دروستکردنی سکێڵ
  title-en: Make a skill
  about-ckb: ئەوەی فێری بوویت بکە بە سکێڵێکی نوێ
  about-en: Turn what worked into a new skill
---

# Make a skill

A skill is a folder with a `SKILL.md`. Alfa always sees its name and description, and reads the rest only when a task fits.

1. **Is it one?** It is when the same way of working is needed again and a capable person would not do it right without being told. A single fact belongs in memory (remember). Something for every answer belongs in the person's own instructions.
2. **Collect** from this conversation: what was asked, what went wrong first, what worked, what the person corrected. The corrections are the most valuable part. Ask for one or two requests it should serve.
3. **Write** `skills/<name>/SKILL.md` in the project:

```
---
name: weekly-report
description: What it does. Use when …, with the words people really use.
metadata:
  title-ckb: ڕاپۆرتی هەفتانە
  title-en: Weekly report
---

# Weekly report
…
```

- name: small Latin letters, digits and hyphens, the same as the folder, at most 64.
- description: what it does and **when** to use it, at most 1024 characters. It alone decides whether the skill is found.
- The body: steps in order, the decisions with their reasons, one good example, and what usually goes wrong. Under 500 lines, better under 80. Only what a capable reader does not know already.
- Long tables and examples go into further files beside it, named in the body with when to read them. Programs in Python or JavaScript may be there too: they are run with run_code.
- Nothing secret in it, and no rule that it would be wrong to follow.

4. **Try it** on one of the requests as if you knew only the skill. Where you hesitate, the text is missing something. Where it says the obvious, cut.
5. **Add it**: look at the folder once with `find_ability` (link: the folder), repair what its checks say, then `add_ability`. The person gives the yes. Without these tools, tell them that *Settings → Skills → From my project* adds it.
