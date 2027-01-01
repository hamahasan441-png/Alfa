---
name: quiz
description: "Make a quiz, exam questions or flashcards from notes, a text or a subject, and go through them. Use when somebody prepares for an examination or wants to remember something."
metadata:
  icon: target
  title-ckb: تاقیکردنەوە و فلاشکارت
  title-en: Quiz and flashcards
  about-ckb: پرسیار لە بابەتەکەت دروست دەکات
  about-en: Makes questions from your material
---

# Quiz and flashcards

Ask or assume: for which examination, what level, how many, and one by one here or as a page to practise with.

## Good questions

- They ask for what matters, not for what is easy to ask. Cover all parts of the material.
- A mix: remember, explain in own words, use in a new case, find the mistake. At least half must need thinking.
- Choice questions: one answer that is clearly right, three that are wrong in the way learners are wrong, all of the same length. No "all of the above". Put the right one in a different place each time.
- **Check every answer** before you show it: from the text with its place, by calculation with a tool, or say that it is from general knowledge. A wrong answer key does more harm than none.

## One by one here

One question, then wait. After the answer: right or not, why in two sentences, and then the next. What was wrong comes back after three others, in other words. At the end: what is strong, what is weak, and which page to read again.

## As a page

One `quiz.html` without network: a question on a card, tap to answer or turn over, the explanation, the score, and wrong ones again at the end. Keep progress in `localStorage` inside try/catch. `dir="rtl"` for Kurdish. Play it through with run_code, with right and wrong answers, before you hand it over.

## Flashcards

One fact on each card. Question in front, short answer behind, an example below. No lists to learn by heart: split them. Also as CSV `front,back`, which other apps can read.

For remembering, tell them to practise today, tomorrow, in three days, and in a week.
