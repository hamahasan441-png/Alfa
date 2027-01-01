---
name: plan-a-project
description: "Turn an agreed idea into a specification and a plan with small steps that can be checked. Use before a piece of work that takes more than an hour or has several parts."
license: MIT, after obra/superpowers by Jesse Vincent, see notices/Superpowers-MIT.txt
metadata:
  icon: list
  title-ckb: پلانی پرۆژە
  title-en: Plan a project
  about-ckb: لە بیرۆکەوە بۆ هەنگاوی ئەنجامدراو
  about-en: From an idea to steps that can be done
---

# Plan a project

Write it so that somebody who knows nothing of this conversation could do it.

## What

- **Aim** in one sentence, and for whom.
- **Done means**: five to ten statements that can be looked at and answered with yes or no. "Somebody without an account can order in under a minute", not "good usability".
- **Not now**: what was considered and left out.
- **Fixed**: time, money, technology, rules.
- **Assumed**: everything you decided without asking.

## How

Read what is already there first. Then steps, in this order: what is most uncertain early, so that a wrong idea shows itself while it is cheap; then a thin version that works from end to end; then the rest.

Each step:

- small enough to finish in one sitting, and useful or testable alone
- names the exact files and what changes in them
- says how one sees that it is done: the command, the test, what the screen shows
- says what it needs from earlier steps

No "and so on", "handle errors", "add tests": say which.

## Look at the plan

Does every statement of "done means" have a step? Does each step have a reason? Are names the same everywhere? What happens if the third step turns out to be impossible?

Save it as `plan.md` with `- [ ]` boxes, keep the boxes true while the work goes on, and change the plan openly when you learn something. For plans outside of software, such as an event, a move or a study, the same applies, with dates and names in place of files.
