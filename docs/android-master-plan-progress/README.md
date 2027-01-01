# Progress on the Android master plan

This folder holds the working ledger and proof for the [ALFA INFINITY PRIME plan](../android-master-plan/).
[Resume from the existing work](../android-master-plan/START.md). The 1.0 ledger schema and card IDs remain valid under plan 2.0.

    python3 docs/android-master-plan/check.py docs/android-master-plan-progress/progress.json

- A01 to A05 passed independent host review (A04: [review3-a04.md](proof/review3-a04.md); A05: [review23-a05-acceptance.md](proof/review23-a05-acceptance.md)).
- A05 was rejected by a second independent review at `32790c3` ([review3-a05.md](proof/review3-a05.md)); fixed in `957ba8d` ([a05-buffy-fix.md](proof/a05-buffy-fix.md)). A third independent review rejected it again at `957ba8d` ([review4-a05-audit.md](proof/review4-a05-audit.md), [frozen set](proof/a05-review4-unseen.json)); fixed in `c837495` ([a05-review4-fix.md](proof/a05-review4-fix.md)). A fourth independent review rejected it at `c837495` ([review5-a05-audit.md](proof/review5-a05-audit.md), [frozen set](proof/a05-review5-unseen.json)); fixed in `446f157` ([a05-review5-fix.md](proof/a05-review5-fix.md)). A fifth independent review rejected it at `446f157` ([review6-a05-audit.md](proof/review6-a05-audit.md), [frozen set](proof/a05-review6-unseen.json)); fixed in `17947a7` ([a05-review6-fix.md](proof/a05-review6-fix.md)). A sixth independent review rejected it at `17947a7` ([review7-a05-audit.md](proof/review7-a05-audit.md), [frozen set](proof/a05-review7-unseen.json)); fixed in `328d05f` ([a05-review7-fix.md](proof/a05-review7-fix.md)). A seventh independent review rejected it at `328d05f` ([review8-a05-audit.md](proof/review8-a05-audit.md), [frozen set](proof/a05-review8-unseen.json)); fixed in `fe292c8` ([a05-review8-fix.md](proof/a05-review8-fix.md)). An eighth independent review rejected it at `fe292c8` ([review9-a05-audit.md](proof/review9-a05-audit.md), [frozen set](proof/a05-review9-unseen.json)); fixed in `1f582d8` ([a05-review9-fix.md](proof/a05-review9-fix.md)). A ninth independent review rejected it at `1f582d8` ([review10-a05-audit.md](proof/review10-a05-audit.md), [frozen set](proof/a05-review10-unseen.json)); fixed in `0494374` ([a05-review10-fix.md](proof/a05-review10-fix.md)). A tenth independent review rejected it at `0494374` ([review11-a05-audit.md](proof/review11-a05-audit.md), [frozen set](proof/a05-review11-unseen.json)); fixed in `e6bc02e` ([a05-review11-fix.md](proof/a05-review11-fix.md)). An eleventh independent review rejected it at `e6bc02e` ([review12-a05-audit.md](proof/review12-a05-audit.md), [frozen set](proof/a05-review12-unseen.json)); fixed in `77d3806` ([a05-review12-fix.md](proof/a05-review12-fix.md)). A twelfth independent review rejected it at `77d3806` ([review13-a05-audit.md](proof/review13-a05-audit.md), [frozen set](proof/a05-review13-unseen.json)); fixed in `6c4c982` ([a05-review13-fix.md](proof/a05-review13-fix.md)). A thirteenth independent review rejected it at `6c4c982` ([review14-a05-audit.md](proof/review14-a05-audit.md), [frozen set](proof/a05-review14-unseen.json)); fixed in `ada5df9` ([a05-review14-fix.md](proof/a05-review14-fix.md)). A fourteenth independent review rejected it at `ada5df9` ([review15-a05-audit.md](proof/review15-a05-audit.md), [frozen set](proof/a05-review15-unseen.json)); fixed in `5daedb2` ([a05-review15-fix.md](proof/a05-review15-fix.md)). A fifteenth independent review rejected it at `5daedb2` ([review16-a05-audit.md](proof/review16-a05-audit.md), [frozen set](proof/a05-review16-unseen.json)); fixed in `b9b9ff6` ([a05-review16-fix.md](proof/a05-review16-fix.md)). A sixteenth independent review rejected it at `b9b9ff6` ([review17-a05-audit.md](proof/review17-a05-audit.md), [frozen set](proof/a05-review17-unseen.json)); fixed in `12eddae8` ([a05-review17-fix.md](proof/a05-review17-fix.md)). A seventeenth independent review rejected it at `12eddae8` ([review18-a05-audit.md](proof/review18-a05-audit.md), [frozen set](proof/a05-review18-unseen.json)); fixed in `6139240` ([a05-review18-fix.md](proof/a05-review18-fix.md)). An eighteenth independent review rejected it at `6139240` ([review19-a05-audit.md](proof/review19-a05-audit.md), [frozen set](proof/a05-review19-unseen.json)); fixed in `1e45b01` ([a05-review19-fix.md](proof/a05-review19-fix.md)). A nineteenth independent review rejected it at `1e45b01` ([review20-a05-audit.md](proof/review20-a05-audit.md), [frozen set](proof/a05-review20-unseen.json)); fixed in `26dea9a` ([a05-review20-fix.md](proof/a05-review20-fix.md)). A twentieth independent review rejected it at `26dea9a` ([review21-a05-audit.md](proof/review21-a05-audit.md), [frozen set](proof/a05-review21-unseen.json)); fixed in `facca19` ([a05-review21-fix.md](proof/a05-review21-fix.md)). A twenty-first independent review rejected it at `facca19` ([review22-a05-audit.md](proof/review22-a05-audit.md), [frozen set](proof/a05-review22-unseen.json)); fixed in `b5c4460` ([a05-review22-fix.md](proof/a05-review22-fix.md)). A twenty-second independent review **accepted** A05 at `93aa02d` / code `b5c4460` ([review23-a05-acceptance.md](proof/review23-a05-acceptance.md), [frozen set](proof/a05-review23-unseen.json), unmet `[]`).
- A06 is blocked on the clean matrix and its review. A05 is accepted; a partial Node 24 matrix at `957ba8d` is recorded ([a06-partial-node24.md](proof/a06-partial-node24.md)); the Node 20/22, package, end-to-end and release lanes are not rerun.
- B01 has a private debug APK. Device testing and independent review are pending. See the [pilot build and device instructions](../../android/README.md).
- No phone or live model was involved in this follow-up.

| Card | Evidence |
|---|---|
| A01 | [baseline](proof/a01-baseline.md) |
| A05 | [routing and limits](proof/a05-routing.md) |
| A02, A03, A04 | [before and after](proof/a02-a04-before-after.txt), [matrix](proof/a06-matrix.md) |
| A06 | [matrix](proof/a06-matrix.md) |
| Reviews | [A01 to A04](proof/review1-a01-a04.md), [A05](proof/review1-a05.md) |
| A04 review | [third review, A04](proof/review3-a04.md) |
| A05 review and fix | [second independent review](proof/review3-a05.md), [unseen set](proof/a05-review3-unseen.json), [owner fixes](proof/a05-buffy-fix.md) |
| A05 third review and fix | [independent audit at 957ba8d](proof/review4-a05-audit.md), [frozen set](proof/a05-review4-unseen.json), [owner fixes](proof/a05-review4-fix.md) |
| A05 fourth review and fix | [independent audit at c837495](proof/review5-a05-audit.md), [frozen set](proof/a05-review5-unseen.json), [owner fixes](proof/a05-review5-fix.md) |
| A05 fifth review and fix | [independent audit at 446f157](proof/review6-a05-audit.md), [frozen set](proof/a05-review6-unseen.json), [owner fixes](proof/a05-review6-fix.md) |
| A05 sixth review and fix | [independent audit at 17947a7](proof/review7-a05-audit.md), [frozen set](proof/a05-review7-unseen.json), [owner fixes](proof/a05-review7-fix.md) |
| A05 seventh review and fix | [independent audit at 328d05f](proof/review8-a05-audit.md), [frozen set](proof/a05-review8-unseen.json), [owner fixes](proof/a05-review8-fix.md) |
| A05 eighth review and fix | [independent audit at fe292c8](proof/review9-a05-audit.md), [frozen set](proof/a05-review9-unseen.json), [owner fixes](proof/a05-review9-fix.md) |
| A05 ninth review and fix | [independent audit at 1f582d8](proof/review10-a05-audit.md), [frozen set](proof/a05-review10-unseen.json), [owner fixes](proof/a05-review10-fix.md) |
| A05 tenth review and fix | [independent audit at 0494374](proof/review11-a05-audit.md), [frozen set](proof/a05-review11-unseen.json), [owner fixes](proof/a05-review11-fix.md) |
| A05 eleventh review and fix | [independent audit at e6bc02e](proof/review12-a05-audit.md), [frozen set](proof/a05-review12-unseen.json), [owner fixes](proof/a05-review12-fix.md) |
| A05 twelfth review and fix | [independent audit at 77d3806](proof/review13-a05-audit.md), [frozen set](proof/a05-review13-unseen.json), [owner fixes](proof/a05-review13-fix.md) |
| A05 thirteenth review and fix | [independent audit at 6c4c982](proof/review14-a05-audit.md), [frozen set](proof/a05-review14-unseen.json), [owner fixes](proof/a05-review14-fix.md) |
| A05 fourteenth review and fix | [independent audit at ada5df9](proof/review15-a05-audit.md), [frozen set](proof/a05-review15-unseen.json), [owner fixes](proof/a05-review15-fix.md) |
| A05 fifteenth review and fix | [independent audit at 5daedb2](proof/review16-a05-audit.md), [frozen set](proof/a05-review16-unseen.json), [owner fixes](proof/a05-review16-fix.md) |
| A05 sixteenth review and fix | [independent audit at b9b9ff6](proof/review17-a05-audit.md), [frozen set](proof/a05-review17-unseen.json), [owner fixes](proof/a05-review17-fix.md) |
| A05 seventeenth review and fix | [independent audit at 12eddae8](proof/review18-a05-audit.md), [frozen set](proof/a05-review18-unseen.json), [owner fixes](proof/a05-review18-fix.md) |
| A05 eighteenth review and fix | [independent audit at 6139240](proof/review19-a05-audit.md), [frozen set](proof/a05-review19-unseen.json), [owner fixes](proof/a05-review19-fix.md) |
| A05 nineteenth review and fix | [independent audit at 1e45b01](proof/review20-a05-audit.md), [frozen set](proof/a05-review20-unseen.json), [owner fixes](proof/a05-review20-fix.md) |
| A05 twentieth review and fix | [independent audit at 26dea9a](proof/review21-a05-audit.md), [frozen set](proof/a05-review21-unseen.json), [owner fixes](proof/a05-review21-fix.md) |
| A05 twenty-first review and fix | [independent audit at facca19](proof/review22-a05-audit.md), [frozen set](proof/a05-review22-unseen.json), [owner fixes](proof/a05-review22-fix.md) |
| A05 acceptance | [independent review at b5c4460](proof/review23-a05-acceptance.md), [frozen set](proof/a05-review23-unseen.json) |
| A06 partial | [Node 24 fast, security and bench lanes at 957ba8d](proof/a06-partial-node24.md) |


## Follow-up evidence after PR 161

- [A01 baseline reconciliation](proof/review2-baseline.md)
- [A02 and A03 independent host checks](proof/review2-host.md)
- [A04 and A05 changes and controls](proof/a04-a05-host.md)
- [A06 suite failures, reruns and open K09 benchmark](proof/a06-integration.md)
- [B01 build, hashes and outstanding device gate](proof/b01-host.md)

- [K09 routing, executor gate and benchmark follow-up](proof/k09-routing-followup.md)

- [CI queue/MCP race corrections and Android build workflow](proof/ci-races-and-android-workflow.md)
- [B01 private documents and unresolved device checks](proof/b01-documents.md)
- [B01 format matrix and byte-for-byte export checks](proof/b01-text-formats.md)
- [B01 project isolation and ZIP round trips](proof/b01-projects.md)
