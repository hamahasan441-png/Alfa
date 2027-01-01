---
name: data-analysis
description: "Analyse a table, CSV or JSON, clean it, and answer questions from it. Use when a person has data and wants to know something from it."
metadata:
  icon: file
  title-ckb: شیکردنەوەی داتا
  title-en: Analyse data
  about-ckb: وەڵامی ڕاستەقینە لە CSV و خشتەوە
  about-en: Real answers from CSV and tables
---

# Analyse data

Every number you say comes from a program you ran. Never read a total off a table with your eyes.

1. **The question.** What will the person decide with the answer? Say it back in one sentence.
2. **Look at the data first** with pandas: rows, columns, types, a few rows from the beginning, middle and end, how many are missing, doubles, smallest and largest. Say what one row is.
3. **Clean it in a program,** never by hand, and leave the original file as it is. Typical: digits in Kurdish or Arabic form, `1.234,50`, dates in several orders, spaces at the ends, ي and ی or ك and ک for one letter, one name written in three ways. Say how many rows each rule changed or removed.
4. **Answer simply first:** count, sum, middle value, per group. Use the median when a few values are huge. Something cleverer only if it changes the answer.
5. **Try to break the answer.** Does the sum agree with a total that is known? Does it hold without the largest customer, or in each half of the time? Is a group too small to say anything?
6. **Keep it:** the cleaned table as CSV and the program as a file, so that it can be repeated.

## Say it

The answer first, in the person's words and with its unit. Then the two or three numbers that carry it, a chart if it helps, then what was cleaned and what is uncertain. Two things that move together are not cause and effect. When the data cannot answer the question, say so, and say what would.

Names, numbers and health of people: show groups, not persons, unless asked.
