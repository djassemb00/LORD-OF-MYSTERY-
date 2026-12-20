# Wasteland Lewdness — native Android port preparation

This folder is separate from the existing Android project. It contains a local, read-only inventory tool and a partial native Kotlin/Compose implementation of the original entry and character attribute allocator.

```sh
python3 wasteland-android/inspect_story.py '/path/to/Wasteland Lewdness.html'
python3 -m unittest discover -s wasteland-android
```

The inventory reports Twine format/version, passage count, entry passage ID, and approximate SugarCube macro counts. It neither runs JavaScript nor copies the game's text or assets. Macro counts are a starting point for reviewing the scripting surface, not a parser or a compatibility guarantee.

Next: run on the complete export, map entry-path links and state mutations, then reproduce that path in a native Kotlin/Compose module and compare outcomes against the browser original. Keep the original export and Assets out of the repository unless redistribution is authorized.

Add `--entry-links` to report direct static links from the entry passage, using passage IDs instead of story text. This approximate inventory recognizes simple `[[Target]]`, `[[Label->Target]]`, `[[Target<-Label]]`, and `[[Label|Target]]` markup; it does not evaluate conditions, link macros, setters, or JavaScript. A resolved link is not proof that the player sees the choice.

## Native prototype

With JDK 17 and Android SDK Platform 35 installed, run `./gradlew :wasteland-android:assembleDebug` from the repository root. The prototype includes a start button, two name fields, and six adjustable character attributes. It also includes optional appearance fields, the survival settings passage, and restores the selected screen, draft, and survival opt-out on restart. It has no WebView or network permission. It is not an APK of the original game.

## Batch migration

```sh
python3 wasteland-android/export_story.py 'google_drive/Wasteland Lewdness.html' wasteland-android/local-story/story.json
```

This writes a versioned intermediate pack with passage IDs, names, tags, source and approximate link/macro metadata. It does not execute scripts, copy global JavaScript or styles, or package original assets. The Android prototype does not read this pack yet. The output includes original narrative text, so keep it under the ignored `local-story/` directory.

The separate `Wasteland Android prototype` GitHub Actions workflow installs JDK 17 and Android SDK 35, runs tests, and uploads a debug APK only if the build passes. It builds the current prototype, not the local story pack.

### Preview on Android

From the prototype start screen, **Import story pack (preview)** opens a local JSON document through Android's picker. The separate, read-only viewer can open a passage by ID and navigate plain links. Passages with unsupported macros, HTML, link setters, or unresolved targets are blocked rather than displaying potentially conditional choices. The original start passage requires SugarCube behavior and is blocked. The viewer does not replace the hand-ported prologue or share its save state.

The preview now interprets a strict integer-only subset of SugarCube: `set` with literal assignments and nested `if`/`else` with integer comparisons. State follows supported links in memory. Opening a passage by ID or returning to the entry resets preview state. Any unsupported command rejects the passage rather than applying a partial state change. The original opening is still blocked by other macros and HTML.

The imported preview now handles literal `IncTime` intervals (up to two decimal places), displays the resulting day and time, and carries clock state along supported links. It initializes clock values from the original StoryInit defaults, not its full JavaScript state. This does not implement dynamic time arguments, LockTime/Fresh(), calendar hooks, or survival effects inside the imported preview.

The native preview renders `showmeter` and `updatemeter` as per-passage progress bars when the expression is a ratio of two initialized integer story variables. It rejects temporary-variable forms and arbitrary expressions; meter rendering does not implement combat, persistent sidebar state, or SugarCube animations. The coverage report counts matching command names, not compatible argument shapes.

## Roadmap

See [the ten-stage migration roadmap](ROADMAP.md) for deliverables, exit criteria, and current verification status.

Stage 1 CI also installs the APK on an API 35 emulator, clears the app data, starts `MainActivity`, and confirms the native start button appears via UI Automator. The artifact is uploaded only after the smoke test passes. With a local device/emulator connected, run `bash wasteland-android/smoke-test.sh` after `assembleDebug` (it clears this prototype's app data).
