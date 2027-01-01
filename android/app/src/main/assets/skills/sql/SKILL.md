---
name: sql
description: "Write, explain, repair or speed up SQL queries. Use for any question that is to be answered from a database."
metadata:
  icon: code
  title-ckb: نووسینی SQL
  title-en: Write SQL
  about-ckb: پرسیارێک لە داتا دەکات بە SQL و تاقی دەکاتەوە
  about-en: Turns a question into SQL and tries it
---

# Write SQL

1. **Know the tables.** Ask for the structure or read it from the files. Do not invent columns. Say which database it is for; when that is unknown write standard SQL and say where others differ.
2. **Say in one sentence what one row of the answer is.** "One row for each customer and month." Most wrong queries miss this.
3. **Build it in steps** with WITH, each step with a name that says what its rows are.
4. **Try it.** In run_code, `sqlite3.connect(":memory:")`, create the tables and a few rows that hurt: a customer without orders, two orders on one day, NULL, a tie. Compare with the result worked out by hand.

## Where it goes wrong

- A join that doubles rows, and then SUM counts twice. Add up first, join afterwards.
- A condition on the right table of a LEFT JOIN in WHERE turns it into an inner join. It belongs in ON.
- NULL is equal to nothing. `NOT IN` with a NULL inside gives no rows; use NOT EXISTS.
- `BETWEEN` with times loses or doubles the last day. Use `>= start AND < next`.
- Whole numbers divided give whole numbers.
- "The latest for each" is ROW_NUMBER() OVER (PARTITION BY … ORDER BY …) with a rule for ties.
- Values from people go in as parameters, never pasted into the text.

## When it is slow

Look at the plan (EXPLAIN) before changing anything. Then, in this order: fewer rows early, an index that fits the filter and then the order, no function around an indexed column, no SELECT *. Say what you could not measure here.

UPDATE and DELETE: show the SELECT with the same condition and its count first, and put the change in a transaction.
