# Alfa app design reference

Source of the clickable Sorani design agreed on 2027-01-01. Plan: [3.1](../MASTER-PLAN-3.1.md).

| File | Screen |
|---|---|
| `Chat.dc.html` | Start screen: chat, mode, thinking level, runtime loaded on request |
| `Settings.dc.html` | Models, providers, phone, sub-agents, more |
| `Library.dc.html` | Import or create a tool or skill, with approval |
| `Runtime.dc.html` | Twelve runtime previews |
| `Main.dc.html` | Task progress, workspace, laboratory |

These are design-canvas sources. They need the design editor's runtime and do not
open as plain web pages. Read the markup for layout, colors, copy and right-to-left
order, and `renderVals()` for states. Everything they show is simulated, except the
phone test in Settings, which times JavaScript and not a model.

Colors: teal `#006B5C`, deep teal `#00493F`, ground `#F5F8F7`, ink `#10211D`,
yellow `#FFC94A`, mint `#CFE9E2`, error `#B3261E`. Type: Vazirmatn.
