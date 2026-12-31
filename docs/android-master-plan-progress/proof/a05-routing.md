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
- K19 forbids an ONLINE MODEL. The CLI passes that on to the model as a
  prohibition but does not enforce it: the CLI's own provider may be online.
  In the app, the inference broker has to enforce it (B03, C-cards).
- K24 "do not run it" is about the imported skill. It is passed on as a
  prohibition and not turned into a ban on every command.
