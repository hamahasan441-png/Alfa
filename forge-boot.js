#!/usr/bin/env node
/** The older name of the `alfa` command. It does the same and says so once, at a terminal. */
globalThis.__FORGE_ALIAS__ = true
await import("./alfa.js")
