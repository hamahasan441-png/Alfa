# Continue here (2027-01-01)

1. A05 was rejected by a second independent review. Fix both as patterns in
   `sorani.js` / `intentcard.js`, with tests, then ask for a third review:
   - "هیچ شتێک X مەکە" with an unknown X (ڕان, ئەپلۆد, دیلیت, ئینستاڵ,
     داونلۆد) becomes "change nothing": the real limit is lost and the
     requested edit is blocked.
   - "چاوەڕێی مۆڵەتی من بکە" and "پێش ئەوەی …، لێم بپرسە" are not read, and
     the intent card is not asked. `readingGaps` only looks at negated sentences.
2. The second review of A01 to A04 stopped at a usage limit, without a result.
   Repeat it.
3. Until A01 is accepted nothing is PASSED and B01 does not open.
4. Android: `:core` is written and tested on a desktop
   ([decision](decisions/B02-engine.md)). Missing: manifest, engine service,
   Room store, file import and export, preview, screens, native Android build, APK.
