# Taste
- Always build both the release and debug variants when verifying work, not just debug (e.g. `assembleDebug` + `assembleRelease`). Confidence: 0.9
- Prefers plan-first workflow for large changes: present the plan, revise it on feedback, and wait for explicit approval before writing any code. Confidence: 0.65
- Prefers incremental delivery on multi-phase work by default: implement one phase then stop so he can test it on a device before continuing, but when he says to finish everything he expects all remaining phases implemented before reporting back. Confidence: 0.55
- Expects tests to be added for each fix or feature introduced (e.g. migration, merge/conflict, and report logic), not just the happy-path implementation. Confidence: 0.6
- Prefers the agent to verify UI changes itself on an Android emulator run headlessly in the background (no window, no audio, no boot animation) instead of handing builds back for him to test manually. Confidence: 0.65
- Dislikes selector/filter chips wrapping into multiple rows ("looks ugly and unprofessional"); wants pickers like location chips kept in a single horizontally scrollable row. Confidence: 0.7
- Wants paired toggle actions (e.g. Present / Serving) to be visually uniform with each other — same size, shape, and styling — rather than one looking like a smaller secondary control. Confidence: 0.65
- Expects in-screen selections (selected location, month/week/date/gathering) to persist across navigation, tab switches, and location changes — never silently reset to a default church or default week. Confidence: 0.7
