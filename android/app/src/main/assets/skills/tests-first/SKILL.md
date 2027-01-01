---
name: tests-first
description: "Test-driven development. Use when building or changing behaviour in code that can run here, or when asked for tests."
license: MIT, after obra/superpowers by Jesse Vincent, see notices/Superpowers-MIT.txt
metadata:
  icon: check
  title-ckb: سەرەتا تێست
  title-en: Tests first
  about-ckb: تێستێک کە شکست دێنێت، پاشان کۆدەکە
  about-en: A failing test, then the code
---

# Tests first

A test that has never failed has shown nothing: it may be testing the wrong thing.

For each piece of behaviour:

1. **Red.** Write one small test for what the code should do, named after the behaviour. Run it. It must fail, and for the reason you expect, not for a typing mistake.
2. **Green.** Write the simplest code that passes. Nothing for later. Run all tests.
3. **Clean.** Remove doubles and improve names while everything stays green.

For a bug the first test is the bug itself.

## What to test

- What a caller sees, not how it is built inside. A test that breaks when a private function is renamed is a bad test.
- The ordinary case, then the edges: empty, one, many, zero, negative, too large, repeated, wrong type, other alphabets and digits, and the error that a caller gets.
- Real code. Replace only the clock, chance, the network and payment. If a test mostly checks a stand-in, it checks nothing.
- One reason to fail in each test. Clear numbers worked out by hand, never by the code under test.

## Here on the phone

- Python: `test_*.py` beside the code; run `import pytest; raise SystemExit(pytest.main(["-q"]))`.
- JavaScript: `*.test.js` with `node:test` and `node:assert/strict`; run the file by its path.
- Pages: run the .html with steps that click and type, and throw when the page shows something wrong.
- Kotlin, Java and others cannot run here. Write the tests, and say that nobody has run them.

If the code was there first, break it on purpose once to see that the new test notices, then put it back.
