---
name: charts
description: "Make a chart, graph or dashboard from numbers. Use whenever data is to be shown as a picture."
metadata:
  icon: sum
  title-ckb: هێڵکاری و چارت
  title-en: Charts
  about-ckb: ژمارە دەکات بە وێنەیەکی ڕوون و ڕاستگۆ
  about-en: Turns numbers into a clear, honest picture
---

# Charts

**First the sentence, then the chart.** Write what the picture should show: "Sales fell after March." That is the title. If there is no sentence, there may be no need for a chart; a small table is often better.

| To show | Use |
|---|---|
| how something changes over time | a line; bars for few periods |
| which is larger | horizontal bars, sorted, starting at zero |
| how two things go together | points |
| how values are spread | a histogram, or a box for each group |
| parts of a whole | bars, or one stacked bar; a pie only for two or three parts |

Avoid two different scales in one picture, 3D, and more than about five colours: make one line strong and the rest grey.

## Honest

Bars start at zero. Say the unit, the period and where the numbers come from. Missing is a gap, not zero. Say when the sample is small. Causes are not in the chart.

## With Python

matplotlib in run_code; `plt.show()` brings the picture into the chat. Size about 6.4 by 4, `dpi=160`, type 11 or larger. Labels at the lines instead of a legend. Take away the top and right frame, and keep faint horizontal lines. Large numbers as 1.2M.

Kurdish and Arabic words: matplotlib may draw the letters apart and in the wrong order. Look at the picture. If it is wrong, use Latin labels, or draw the chart as SVG in an HTML page, where they are right.

## As a page

Inline SVG in HTML, with a `viewBox`, so that it fits a phone. Write values beside the marks, since a finger cannot hover. Add a `<title>` and the table below for those who cannot see it.

Always look at the finished picture before you hand it over: overlapping words, cut edges, a scale that misleads.
