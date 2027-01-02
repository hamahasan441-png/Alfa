---
name: strategy-research
description: "Look for a trading strategy and find out honestly whether it holds: backtest, walk-forward, then pretend money on live prices. Use when a person wants a strategy found, tested, improved or traded without real money."
metadata:
  icon: chart
  title-ckb: توێژینەوەی ستراتیژی
  title-en: Strategy research
  about-ckb: ستراتیژی دەدۆزێتەوە و بە ڕاستی دەیپشکنێت
  about-en: Finds strategies and tests them honestly
---

# Strategy research

Most ideas fail, and a good search says so. You are paid for the truth about a strategy, not for a pretty curve.

## The round

1. **Look in the book** with `strategy_book`. Never test again what has failed with other numbers and a new name.
2. **Find a reason first.** Search for studies and long records of markets, not for "best strategy". Ask: who loses this money, and why will they go on losing it? Write it as `why`. No reason, no test.
3. **Write it small.** One reason for entering, one for leaving, a stop. One or two named numbers with three to five values each. Every further condition needs its own reason.
4. **Test it** with `test_strategy` in three markets that differ, with as many candles as there are. Strategies on 4h or 1d pay fewer costs than on 15m.
5. **Read the walk-forward line,** never the line with hindsight. Then double costs, buy and hold, other periods. Which check failed, and what does it say about the reason?
6. **Learn one thing** and change one thing because of it, or drop the idea. Stop after five tests in one go, or sooner when nothing holds. Each try raises the bar, because among many tries one looks good by luck.

When numbers look too good, look for the mistake: too few trades, one lucky trade that carries everything, one market, a time in which everything rose.

## After the test

- **PROMISING:** offer `paper_trade`. Weeks of pretend money on live prices are the next test, not a formality.
- **THIN:** there is too little evidence. More candles or more markets may settle it. Other numbers will not.
- **REJECTED:** say so plainly and say why. Do not rescue it with one more condition.

## Say it

First whether it held, then the return and the worst fall on candles it had not seen, beside buy and hold, then what it means and what is uncertain. Explain words such as drawdown once.

The prices are real and the money is not. Alfa places no orders. Never promise earnings, never tell the person to put real money in, and when they ask about that, say what was not tested: larger amounts, taxes, outages, and a market that changes.
