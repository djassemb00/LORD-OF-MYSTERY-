# Native Android port — 10-stage roadmap

Goal: preserve the original Wasteland Lewdness 0.78.0 experience in a native Kotlin/Compose Android app, without WebView. The numbering describes dependency order, not equal effort or percent complete. Work in batches by engine feature and playable route; do not write one Compose screen per passage.

| Stage | Deliverable | Exit criteria | Status |
| --- | --- | --- | --- |
| 1. Baseline build | Repeatable JDK 17 / SDK 35 build and debug APK | Kotlin tests and `assembleDebug` pass in CI; APK installs and starts on an emulator or device | Complete — API 35 emulator verified; debug APK archived |
| 2. Source inventory | Versioned pack for all 2,119 passages and migration reports | Passage IDs and entry are verified; compiler reports unresolved links, asset references and script blockers; source and generated pack stay out of Git | Static inventory verified against Drive listings: 307 of 308 paths match; one candidate alias documented; dynamic targets remain outside static audit |
| 3. Native story engine | One renderer with typed state, commands, setters, links and history | Imported opening and character creation run without manual duplicate screens; unsupported syntax fails explicitly; parity fixtures pass | Original opening → character creation verified on JVM engine; Android import/UI parity not yet verified |
| 4. Assets and presentation | Native text formatting, image loading and audio lifecycle | A representative route shows its images, plays the expected audio, and works offline; loading errors are visible and no browser is used | In progress: API 35 smoke passed with airplane mode and synthetic media; original cover/audio playback still needs a local Android run |
| 5. Certified prologue | Character creation through arrival in Nogas | Original choices, branches, conditions, state changes and checkpoints in the prologue pass parity checks | Some paths hand-ported; not certified |
| 6. Shared gameplay systems | Inventory, gear, economy, time, survival, combat and rewards | Buy/sell/use and one complete encounter are verified end-to-end; reaction to failure, equipment and status changes matches reference | Inventory, transactions and survival partial; combat incomplete |
| 7. Quests and first hub | Fully playable Nogas, initial quests and exits | NPC dialogue, journal updates, quest branches, shops and departure work without dead-end placeholders | Selected conversations and purchases implemented |
| 8. World migration | Remaining locations, quests, companions and endings | Each reachable route is classified and tested; no unresolved links or unsupported gameplay commands in the release scope | Pending |
| 9. Save and device QA | Versioned saves, migration, recovery and Android compatibility checks | Restore and upgrade tested; offline flow, touch, screen sizes, lifecycle and performance checked on emulator and physical hardware | Basic local save/checkpoint exists; compatibility unverified |
| 10. Release | Signed Android APK and release documentation | Full scoped routes pass regression tests, asset distribution rights are cleared, APK installs on supported Android versions, and known limitations are recorded | Pending |

## Reporting

- Separate passage extraction, command/argument compatibility, verified playable routes, and build status. Matching an opcode name is not proof that a passage works.
- A stage is complete only when its exit criteria pass. Do not count synthetic tests as Android device verification.
- Stage 1 passed in [CI run 50695925173](https://github.com/djassemb00/LORD-OF-MYSTERY-/actions/runs/50695925173): Kotlin unit tests, debug APK build, emulator installation, and the native start-screen check succeeded. The next gate is to finish the source audit (stage 2), then demonstrate an imported opening route powered by the shared engine and assets (stages 3–4). Use that route to validate the batch approach before expanding manually ported scenes.
