# OMNI PC — Jarvis for your computer

Same OMNI brain, same HUD look as the mobile app — but it **controls this PC**.
No PC configuration, no phone settings, no phone controller app. Just run it and talk/type.

## Start (Windows 10 / 11)
1. Double-click **`START_OMNI_PC.bat`**
   (Python is installed automatically the first time if it is missing. Nothing else to install.)
2. OMNI opens in its own phone-style window.
3. First launch only: paste your Gemini API key (free: https://aistudio.google.com/apikey).
   It is saved in `pc/.env`. If `GEMINI_API_KEY` is already in the project `.env`, it is picked up automatically.

## What it can do
| Say / type | What happens |
|---|---|
| "Chrome খোলো", "open Spotify" | launches any installed app by plain name |
| "YouTube e lo-fi search koro" | opens pages, searches Google, clicks and types for you |
| "volume 30 koro", "mute", "lock korO" | volume, media keys, lock, brightness, screenshot, sleep/restart/shutdown |
| "Notepad e ekta note lekho" | multi-step: opens, waits, types (AGENT mode uses screenshots) |
| any question | answers in Bangla / English / Banglish (TEACHER mode = English & Chemistry tutor) |

Tabs: **HOME** (orb + conversation + mic), **CONTROL** (telemetry, quick buttons, volume, launcher), **AGENT** (4-agent squad + live log).
Mic: Chrome/Edge speech recognition, `BN`/`EN` button switches language.
* **START AI / STOP AI:** START AI starts listening instantly (live words appear as you speak); pressing it again stops everything immediately — voice, mic and any running task. Half-heard speech is never sent as a command when you stop.
* **Avatar animation:** Female (Aria) and Male (Archer) both have real lip-sync driven by the actual voice audio, natural eye blinking, subtle head sway/breathing and a gentle hair breeze while speaking. Your avatar choice is remembered.
* **Instant replies:** you see/hear "হ্যাঁ Mubarak Sir, এখনই করছি" right away; text and voice arrive together in real time. Plain questions are answered without a screenshot round-trip.
* **Never-refuse agent:** the agent never says "পারবো না" — it starts acting the moment you speak (open WhatsApp → tap the contact → type the message). ASSISTANT mode = conversation + quick one-step control; AGENT mode = autonomous multi-step execution.

## Safety (GUARDIAN-CORE)
* Shutdown / restart / sleep, shell commands and Alt+F4 always ask **ALLOW / DENY** first.
* **■** stops the current task instantly.
* **Permission first:** anything that deletes, moves, renames, rewrites, overwrites or edits an existing file (shell commands, Delete / Ctrl+S / Ctrl+X / F2, typing into an already-saved document) always pops up **ALLOW / DENY** before it runs.
* The server listens on `127.0.0.1` only (this PC) and every request needs a private per-launch token plus a valid Host/Origin — other websites or devices cannot control your PC.
* Phone/LAN access is **off by default**. To enable it set `OMNI_ALLOW_LAN=1` before launching; pairing PINs then expire after 10 minutes.

## Files
```
pc/
  START_OMNI_PC.bat      double-click launcher (Windows)
  start_omni_pc.sh       launcher for macOS / Linux (best effort)
  omni_pc/
    main.py              starts server + opens the app window
    server.py            local API + serves the UI
    agent.py             Gemini agent loop (port of GeminiAgentClient + orchestrator)
    control.py           mouse / keyboard / windows / screenshot / power  (stdlib ctypes, Windows)
    apps.py              installed-app discovery
    telemetry.py         CPU / RAM / disk / battery
    web/                 HUD UI (same colors, fonts, themes, orb and avatars as the Android app)
  tests/                 python -m unittest discover -s tests -v
```

## Notes
* Windows is the fully supported target. macOS/Linux work for the UI, apps and basic control (needs `xdotool` on Linux).
* Brightness works on laptops (built-in display); desktop monitors need their own buttons.
* `OMNI_DRY_RUN=1` logs actions instead of performing them (safe demo / testing).
* **401 "API key not valid"?** Your saved key is dead/revoked (keys shared publicly get auto-blocked by Google). Open **Settings (🔑)**, paste a fresh key from https://aistudio.google.com/apikey and press **ACTIVATE** — OMNI verifies the key with Google first and only saves it if Google accepts it. Talking still works offline-style (speech detection), but replies need a valid key.
* The Android app in `app/` is unchanged.
