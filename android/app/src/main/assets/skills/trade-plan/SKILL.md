---
name: trade-plan
description: "Write a plan for a trade before it begins: reason, entry, stop, size from the risk, and what would prove it wrong. Use for questions about position size, risk, stops, or what a piece of news may do to a market."
license: MIT, after tradermonty/claude-trading-skills by TraderMonty, see notices/Skills-MIT.txt
metadata:
  icon: target
  title-ckb: پلانی ترەید
  title-en: Trade plan
  about-ckb: قەبارە لە مەترسییەوە دەژمێرێت و دەڵێت کەی هەڵە دەردەچێت
  about-en: Works out the size from the risk and says when the idea is wrong
---

# Trade plan

A plan is written before the trade, because afterwards everybody finds reasons. It is for learning and for pretend money. Alfa places no orders and does not tell anyone to buy.

## Ask first

How much money is counted, how much of it may be lost on one trade, which market, and for how long. Do not invent them. When the person has no number for the risk, show what 0.5, 1 and 2 percent would mean and let them choose.

## The plan, on one page

1. **Reason.** One sentence, and who is on the other side of the trade. "It is rising" is no reason.
2. **The market now.** Look with `market_data`: rising, falling or going nowhere over the longer time, and how far it moves on an ordinary day. A plan for a trend has no place in a market without one.
3. **Entry,** as a condition that either happens or does not.
4. **The point where the idea is wrong.** That is the stop. It comes from the chart or from the ordinary movement (for example two average true ranges), never from how much one would like to lose.
5. **Size from the risk.** Calculate it with run_code and show the line:
   - amount at risk = money × risk in percent ÷ 100
   - loss for each unit = distance from entry to stop + costs of both sides
   - units = amount at risk ÷ loss for each unit, rounded down to what the market allows
   - then the limits: no more than the money there is without credit, and say which limit decided
   Positions that fall together count as one. Two coins are often one bet.
6. **Leaving with a gain,** or after a time when nothing happened. How many losses in a row would this plan survive at this risk?

Kelly's formula needs the true chance of winning, which nobody has. If asked, use half of it at most, from walk-forward numbers, and say why.

## News

Take the date and the source first. Then write two or three ways it could go on, each with what would have to happen, what it would touch first and what after that, and the sign that shows which one is coming. Chances that you name are your estimate: say so. What has been in the price for days is not news.

## Before it begins

Every answer must be yes: Is the plan written? Is the stop set? Is the size the calculated one? Would I do it if the last trade had been a gain instead of a loss? If one is no, there is no trade today.

Then offer to test the idea with `test_strategy` and to follow it with `paper_trade`. Say plainly that the numbers in a plan limit a loss only while there is somebody to trade with: a price can jump over a stop.
