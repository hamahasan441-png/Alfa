---
name: web-page
description: "Design and build a web page, landing page or interface in HTML and CSS that looks deliberate. Use whenever the look of a page matters."
metadata:
  icon: globe
  title-ckb: پەڕەی وێبی جوان
  title-en: A beautiful web page
  about-ckb: پەڕەیەک کە لە شێوەی ئامادەکراوی ئۆتۆماتیکی ناچێت
  about-en: A page that does not look machine-made
---

# A beautiful web page

## Decide before you write

Who reads it, on what, and what should they do? Then choose **one** idea for the look, in a sentence: "like a printed concert programme", "a calm tool, like a good watch". Everything follows from it. If any other page could wear the same look, choose again.

- **Type** carries most of the look. One face with character for headings, one quiet one for reading. Here nothing loads from the network, so use system faces well: size, weight, width and space. For Kurdish text: `"Vazirmatn", "Noto Naskh Arabic", "Segoe UI", Tahoma, sans-serif`, line height 1.8 or more, no letter spacing, no italics.
- **Colour**: a ground, an ink, one accent, and quiet steps between. Not violet on white. Put them in CSS variables, with a dark set.
- **Space**: steps from one scale (4, 8, 12, 20, 32, 52). Uneven on purpose is better than everything in centred cards.
- **One thing** that people will remember: a large number, a drawn line, an unusual grid. Not five.

## Build it

- Start at 360 pixels wide, then wider with `clamp()`, grid and `minmax`. Nothing scrolls sideways.
- Real words and plausible content, never lorem ipsum. Do not invent reviews, customers or numbers about a real business: leave a marked gap.
- Right to left: `<html lang="ckb" dir="rtl">` and logical properties (`margin-inline-start`, `inset-inline-end`), and `<bdi>` around Latin names and numbers.
- Real elements: `button`, `a`, `label`, one `h1`. Contrast 4.5 to 1. Visible focus. Targets of 44 pixels. Respect `prefers-reduced-motion`.
- Motion explains: one good entrance, short answers to a touch, 150 to 250 ms, only transform and opacity.
- Pictures as inline SVG or CSS. One file unless the person wants more.

## Look at it

Open it with run_code, look at the picture, press everything. Then ask: what would a designer remove? Remove it. Check long words, empty lists and large text. Say what was tried.
