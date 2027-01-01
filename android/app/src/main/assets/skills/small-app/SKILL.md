---
name: small-app
description: "Build a small tool, calculator, tracker or game as one HTML file that works offline. Use when someone wants something they can use, not only look at."
metadata:
  icon: run
  title-ckb: ئەپێکی بچووک لە یەک فایلدا
  title-en: A small app in one file
  about-ckb: ئامراز یان یاری کە بێ ئینتەرنێت کار دەکات
  about-en: A tool or game that works offline
---

# A small app in one file

1. **Name the one thing it is for** and the two or three steps of using it. Build that completely before anything else. Ask only if the answer changes what it is.
2. **Keep the state in one object.** One function draws the screen from it; every action changes the state and draws again. No truth kept in the page itself.
3. **Write it** as one `index.html` with its CSS and JavaScript inside, nothing from the network.
4. **Play it through** with run_code: click, type, and compare what the page shows with what it should. Do it for the ordinary way, for empty, for wrong input, and for doing things in a strange order. Repair and repeat.

## Things that are always needed

- Empty, full and wrong each have a look and a sentence that helps.
- Undo is kinder than "are you sure".
- Keep data with `localStorage` inside try/catch, with a version number, and work without it too: in Alfa's own preview nothing is kept, and the app should say when it cannot keep things. Offer export and import as text.
- Kurdish and Arabic digits in input: change ٠–٩ and ۰–۹ to 0–9 before counting.
- Money in whole units. Dates with `Intl.DateTimeFormat`.
- Large targets, no hover-only parts, `inputmode` for numbers, room for the keyboard.

## Games

A loop with `requestAnimationFrame` and time steps, so that it runs equally fast on every phone. Touch and keys both. It can be lost, restarted and paused, and pauses when the page is hidden. Get the feel right with three numbers at the top of the file before adding levels.

Put user text into the page with `textContent`, never `innerHTML`.

Finish with: what it does, what was tried, and what it does not do.
