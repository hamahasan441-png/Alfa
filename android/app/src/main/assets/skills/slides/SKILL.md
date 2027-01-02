---
name: slides
description: "Make a presentation or slide deck, as one HTML file that opens full screen on a phone or computer. Use when someone must present something."
metadata:
  icon: image
  title-ckb: پێشکەشکردن بە سلاید
  title-en: Slides
  about-ckb: پێشکەشکردنێک لە یەک فایلی HTML دا
  about-en: A presentation in one HTML file
---

# Slides

1. **Ask or assume, and say so:** who listens, how long, and what they should think or do afterwards.
2. **Write the story as one sentence for each slide,** in order. Reading only those sentences must make sense. Each becomes the headline: "Half of our customers never come back", not "Customer statistics". About one slide a minute.
3. **One idea for each slide.** A headline, and one thing that proves or shows it: a number, a chart, a picture, a short comparison. What you will say goes into the notes, not onto the slide.
4. **Make it** as one `slides.html`:
   - each slide a `section` of 16 to 9, scaled to the screen; type not under 24 px at 1280 wide, headlines 44 or more
   - next and back with arrow keys, space, a tap on either half, and a swipe; the number of the slide in a corner; `#5` in the address opens the fifth
   - notes in an `aside`, shown with N; `@media print` puts one slide on each page, so that it can be saved as PDF
   - for Kurdish, `dir="rtl"`, and then the left arrow goes on
   - one look for all: a ground, an ink, an accent, two sizes of type, the same margins
5. **Look at every slide** with run_code, one picture each. Repair what runs over, is too full or too small.

The first slide says what it is about and for whom; the last one says what should happen now, not "Questions?".

Numbers on slides need their source in small type. Do not invent any. A PowerPoint file cannot be made here; say so when one is asked for and offer this. For something to hand out, make_document makes a PDF or Word file.
