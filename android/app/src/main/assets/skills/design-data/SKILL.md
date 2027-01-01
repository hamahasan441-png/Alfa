---
name: design-data
description: "Design a database schema, data model or HTTP API, or judge one. Use before code that stores data or that other programs will call."
metadata:
  icon: folder
  title-ckb: دیزاینی داتا و API
  title-en: Design data and an API
  about-ckb: پێکهاتەیەک کە دواتر پەشیمان نابیتەوە
  about-en: A structure you will not regret
---

# Design data and an API

Code is easy to change later. Stored data and a published address are not.

## First ask the questions that will be asked of it

Write down the five to ten things the program must be able to do, in the person's words, and how often. Every choice below is measured against that list.

## Data

- A table, or a kind of document, for each thing that lives on its own; a link table where many belong to many.
- A key that never changes and means nothing. Names, e-mail addresses and phone numbers change.
- Let the database refuse what is impossible: required, unique, foreign key, check. Code forgets.
- Money as whole cents or decimal, with its currency. Time in UTC, and the person's zone beside it when the local day matters. Text in UTF-8, with room for Kurdish and Arabic.
- What was true at the time, such as the price of an order, is copied; everything else stands in one place.
- An index for each frequent question, and not more: each one slows writing.
- Deleting: decide for each thing whether it goes, is hidden, or takes others with it.
- A change to a live structure comes in steps that the old program survives: add, fill, switch, remove.

## HTTP

- Nouns for addresses, `/orders/17/items`, and verbs from HTTP. GET changes nothing. Repeating PUT or DELETE does no harm; let POST take a key against doubles.
- The same form everywhere: one style of names, ISO 8601 for times, one form for errors with a code for programs and a sentence for people.
- 400 wrong input, 401 who are you, 403 not allowed, 404 not there, 409 conflict, 422 understood but not possible, 429 too many, 5xx our fault.
- Lists come in pages from the first day, with a cursor.
- Say who may do what at every address, next to it.
- New fields may be added. Nothing is renamed or removed without a new version.

Deliver: the list of questions, the structure as SQL or a table, one example request and answer for each address, and the two or three choices that would be dear to change, with the reason for each. Try SQL with Python's sqlite3 in run_code and a few rows of real-looking data.
