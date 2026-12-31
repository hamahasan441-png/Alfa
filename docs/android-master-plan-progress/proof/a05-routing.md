# A05: the 30 bilingual cases

One script, the same 30 pairs, before (`7fc2bad`) and after (`24f0a90`).

| Same result in Sorani and English | Before | After |
|---|---|---|
| Size class | 16 | 24 (differ: K11, K20, K21, K23, K27, K29, one step each) |
| Web chat: chat or agent | 22 | 30 |
| Intent and "may change files" | 14 | 30 |
| Enforced limits | not enforced in either language | 30 |

Routed to the intent the case expects, in both languages: 30 of 30. The mapping
from the plan's labels to the CLI's intents is the `EXPECT` table in
`tests/test-sorani.mjs`.

What this does not show:

- The mapping was written by the implementer after reading the cases, and eleven
  cases expect the default, `inspect`. An independent reviewer should judge it.
- These are known requests. Three sets of 24, 20 and 18 requests were written
  before they were run. First results: 17/24, 9/20, 10/18. After fixing what
  they showed: 22/24, 17/20, 15/18, with one limit missed (H18) and none
  invented. They are regression tests now. New requests by a Sorani speaker
  are still needed for an honest measure.
- No language model was judged. The runs use a scripted provider.

## After the first independent review

The review (`review1-a05.md`) rejected the card. All 30 pairs passed, but 30 new
requests did not: common ways of saying "do not" in Sorani were read and not
enforced, named folders were not protected, an answer to one question counted
for another that began the same, and the expected intent for K26 was wrong.
Fixed in `fe0f0d5`; the review's sentences are section 3b of
`tests/test-sorani.mjs`. They are known now, so they do not measure new ones.

- K19: "do not use an online model" is enforced for every model call since
  `d32c28a` (`tests/test-model-scope.mjs`).
- K24: "do not run it" blocks that skill's or script's own run and nothing else.
- C17 in the third set had no limit written down for "do not fix it, only say
  the reason". It is one, and the label was corrected.
- Open, and not a safety matter: K07, K21, K22 and K27 are file or memory
  actions, but the CLI's web chat answers them in chat, in both languages.
