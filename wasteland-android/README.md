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

From the prototype start screen, **Import story pack (preview)** opens a local JSON document through Android's picker. The separate, read-only viewer can open a passage by ID and navigate plain links. Passages with unsupported macros, unsupported HTML, unsupported link setters, or unresolved targets are blocked rather than displaying potentially conditional choices. The original start passage requires SugarCube behavior and is blocked. The viewer does not replace the hand-ported prologue or share its save state.

The preview now interprets a strict integer-only subset of SugarCube: `set` with literal assignments and nested `if`/`else` with integer comparisons. State follows supported links in memory. Opening a passage by ID or returning to the entry resets preview state. Any unsupported command rejects the passage rather than applying a partial state change. The original opening is still blocked by other macros and HTML.

The imported preview now handles literal `IncTime` intervals (up to two decimal places), displays the resulting day and time, and carries clock state along supported links. It initializes clock values from the original StoryInit defaults, not its full JavaScript state. This does not implement dynamic time arguments, LockTime/Fresh(), calendar hooks, or survival effects inside the imported preview.

The native preview renders `showmeter` and `updatemeter` as per-passage progress bars when the expression is a ratio of two initialized integer story variables. It rejects temporary-variable forms and arbitrary expressions; meter rendering does not implement combat, persistent sidebar state, or SugarCube animations. The coverage report counts matching command names, not compatible argument shapes.

## Roadmap

See [the ten-stage migration roadmap](ROADMAP.md) for deliverables, exit criteria, and current verification status.

Stage 1 CI also installs the APK on an API 35 emulator, clears the app data, starts `MainActivity`, and confirms the native start button appears via UI Automator. The artifact is uploaded only after the smoke test passes. With a local device/emulator connected, run `bash wasteland-android/smoke-test.sh` after `assembleDebug` (it clears this prototype's app data).

### Stage 2 source audit

```sh
python3 wasteland-android/audit_story.py wasteland-android/local-story/story.json \
  > wasteland-android/local-story/audit.json
```

Optionally add `--assets-root /path/to/Assets` to verify which referenced files exist locally. On the original export the audit recognized 4,261 static links to unique passages and 167 dynamic candidates; 1,557 link matches include setters (an overlapping count). It inventoried 308 quoted Assets paths and 9 cached audio track names. This is a static scan: runtime-generated links, arbitrary JavaScript, and interpolated asset paths are not fully covered. Actual asset files were not checked.

Stage 2 Drive comparison: 307 of 308 literal paths matched the names listed in all six image ZIPs and the Drive audio folder. The only mismatch was `Assets/img/items/lake.png` (passages 2106–2108); `locations.zip` contains `locations/lake.png`. Treat `Assets/img/locations/lake.png` as a candidate migration alias and verify visually in stage 4. No archive was extracted or packaged. This checks names, not file integrity or runtime-computed references.

Stage 3: the preview supports integer `elseif` branches and selected-link setters such as `[[Continue|Next][$flag to 1]]`. Each choice computes a separate destination state; rendering and unselected links do not apply it. Arbitrary expressions and JavaScript setters remain blocked. The original opening still requires additional audio and markup support.

The imported preview projects simple headings, paragraphs, line breaks, and emphasis into plain native text. Local `Assets/img/` image references become labelled placeholders until the media integration stage. Unsupported tags, remote images and event attributes are rejected; arbitrary HTML is not rendered.

The preview recognizes the opening's `audio :all stop` and literal track play/loop/volume forms as inert media cues, and projects HTTPS anchor labels to plain text. It does not play tracks or open links. A synthetic opening-style fixture checks the combined rendering, audio cues and navigation state. The original opening requires a build and device test; its character-creation destination still uses unsupported form commands.

The preview renders simple `textbox` commands as native editable fields. Entered text is retained in memory while following links and reset on a manual passage jump or a new import. This is form UI only: string values are not yet available to SugarCube comparisons, interpolation, or saves. Character creation still depends on action links, replacements and popups.

The integer evaluator supports `++`, `--`, `+=` and `-=` with literal operands, both in `set` and link setters. Statements execute in source order, require initialized arithmetic targets, and reject integer overflow without committing partial updates. Compound JavaScript expressions remain unsupported.

Simple in-place `link` actions with one `set` macro now expose a native button and refresh the current passage after a click. In this first subset, action passages cannot also contain entry mutations, audio events, or time advances: rejecting that combination prevents replaying entry effects. Nested action conditions, `replace` and popups are still unsupported.

Integer conditions can combine literal comparisons with `and` / `or` or their `&&` / `||` spellings (whitespace-separated). AND binds more tightly, and evaluation short-circuits. Parentheses, arbitrary arithmetic expressions, and character-creation macros that remain unsupported are still blocked.

The start screen now offers a bundled synthetic **Run engine demo**, independent of the original content and Drive. It demonstrates link setters, conditionals and clock advancement. **Previous passage** restores the incoming variables and text fields for up to 32 in-memory transitions; resetting or manually jumping clears this history. This is not a persistent save or an original-story route.

The emulator smoke script now exercises the demo end to end: it checks the conditional result and 00:05 clock after advancing, then verifies that returning restores 00:00. No downloaded assets or original story files are required by CI.

In-place actions can now execute multiple integer assignments under nested `if` / `elseif` / `else` guards. Re-rendering at an allocation cap leaves scores unchanged. Non-state commands inside actions (including `replace`, popups, and arbitrary JavaScript) are rejected rather than silently discarded.

A narrow `replace` pattern is now supported for the original attribute-counter layout: `replace '#id'` containing only `print $integer`, with a matching numeric `<span id="id">`. The preview binds the slot to that variable and redraws it after actions without a DOM. Missing, duplicate, or conflicting bindings are rejected. Other replacements and popup forms remain unsupported.

The preview supports `link` actions whose sole body is a literal `popup` command targeting a read-only passage. Popups never apply story state. Action pages may also contain unconditional literal entry assignments when actions preserve those values; conditional/arithmetic entry mutations and time/audio effects remain blocked on action pages.

The preview reads the audited standalone clock and seven attribute/point integer initializers directly from the imported `StoryInit` passage. It does not execute StoryInit or seed unrelated keys. A synthetic integration fixture covers the original-shaped opening button, initial stats, text field and conditional attribute update as one path. The full original pack still needs an on-device test.

### Verify the actual original opening (opt-in)

On a machine with JDK 17 and Android SDK 35, generate the ignored pack and run:

```sh
WASTELAND_STORY_PACK="$PWD/wasteland-android/local-story/story.json" \
  ./gradlew :wasteland-android:testDebugUnitTest --rerun-tasks \
  --tests com.arena.wasteland.OriginalOpeningTest
```

The test parses the actual pack, follows the opening choice into character creation, and checks the Dexterity and point counters before and after clicking the corresponding action. It skips when no pack is supplied, so published CI verifies synthetic fixtures only. A passing JVM test does not replace importing the actual pack in the Android UI.

The imported character form labels known inputs and uses numeric replacement targets to distinguish the original identical `[+]` / `[-]` links (for example, **Increase Dexterity**). Actions whose guard would make no change are disabled. Labels are presentation only; they do not change pack choices, guard rules, or counter state.

The preview supports `linkreplace` as native expandable information for static prose, including the original hunger/thirst information block. It rejects executable content, nested links and images in the reveal body. Survival-setting popups that modify story state are still unsupported.

A popup may also contain unconditional literal integer assignments. The preview applies them only when the player opens the popup and only if re-rendering the parent preserves the updated state. This supports the original survival opt-out flag (`thsystem = 2`); it does not implement the full survival simulation inside the imported runtime.

The imported route now supports the symbolic integer comparisons used by trait selection (`<=`, `>=`, `==`, and related operators). Audited base health/currency values are read from the literal initialization lines. Native text substitutes initialized integer values and entered fields after link/markup parsing, so typed text cannot add actions. A local Kotlin harness using the real passage data verified the ten trait choices and the Hedge Your Bets reward (100 g of gunpowder) through the original character summary; Android UI verification of the original pack remains pending.

The imported route now supports literal string assignments alongside integers and the original `SetDay` calendar labels for days 1–365. String story state is carried through selected links and preview history separately from typed form inputs. A local JVM check with the original data reached Tower City at 08:53, assigned Clean Clothes and Shoes, and activated both introductory quest flags in the following passage. String comparisons, full calendar hooks, and Android UI verification of the original pack remain pending.

The imported prologue now handles the narrow `Math.clamp($health -= N, 0, $maxHealth)` setter pattern without executing JavaScript. A local Kotlin check of the actual passages reached the wasteland, confirmed the starting item counts and half-full canteen, and verified the walking transition's 20-point health cost and clock updates (10:23 then 18:43). The next original encounter and Android-device verification are still pending.

The imported encounter now supports literal string equality guards and carries the original initial weapon state. When the starting pipe gun is present, the preview can toggle its equipped state and update eligible choices. Local Kotlin verification with real passages confirmed the opening encounter, the gated firing option, waiting, and the successful hiding choices. This does not yet port the subsequent combat outcomes or survival side effects to the imported engine.

The original successful-hide route now runs through the imported Nogas arrival and first meeting with Frank in local Kotlin checks. `IncGameDay` updates the audited calendar without overwriting the explicitly assigned clock time, and literal time advances refresh the calendar on midnight rollover. The test confirmed the day-two 06:20 state, hide outcome flag, and Frank recognizing the entered name. This does not verify the other outcomes, town gameplay, or original-pack import on an Android device.

After the first introduction, the imported Nogas Bar hub, Frank's dialogue menu, and the order menu render from the original pack in local Kotlin checks. Numeric conditions can compare two variables; a missing operand makes ordering comparisons false. The one Nogas investment timer is explicitly inactive in this preview, and its clearing command is accepted only inside the inactive branch. Actual investment scheduling, purchases in the imported runtime, and original-pack UI verification remain pending.

### Original-pack Android smoke test

With a device or emulator connected over ADB and the prototype at its start screen:

```sh
bash wasteland-android/smoke-test.sh path/to/debug.apk wasteland-android/local-story/story.json
```

This pushes the ignored pack to the device's Downloads without erasing app data. When prompted, use the app's standard Android picker to select `wasteland-story.json`. The script then checks the imported passage count, taps the real opening link and the Dexterity control, and checks both counters. Original content stays off CI. On a device with an existing game, return to the start screen before running; the script deliberately does not reset your save in original-pack mode. Delete the copy from Downloads afterward if you no longer need it.

The built-in emulator demo is now decoded from JSON by the same `StoryPack.parse` path as imported files. CI can check the decoder and navigation without exposing the original pack. Separate format tests cover Unicode passage labels and rejection of duplicate IDs, missing entry IDs, and unsupported formats. Android's document picker with the original pack still requires the opt-in device smoke test.

The emulator smoke test also pushes a small synthetic JSON file to Downloads and imports it through Android's actual document picker. It verifies that following a link from that file applies its setter and exposes the expected result. The picker initially requests Downloads (the platform may choose another location on a user's device). The private original pack is still not uploaded to CI.

For local images and audio, select the extracted `Assets` directory in the imported preview (the folder containing `img`). The app follows only validated local image paths under `img`, reads them via Android's document provider, downsamples large sources off the UI thread, and shows a placeholder for missing files. ZIP files must be extracted first; this does not package, upload, or fetch the images over the network.

Audio preview is opt-in: choose the extracted Assets tree and tap **Enable story audio**. Local `cacheaudio` declarations map track IDs to audio files, and supported stop/play cues select one track with loop/volume settings. Playback pauses in the background, stops when leaving the preview, and carries the current cue through passage history. This does not implement channel mixing, playlist behavior, or full SugarCube audio commands.

The extended emulator test generates a small PNG, selects its containing Assets tree through Android's folder picker, and verifies that the native image is rendered using its accessibility description. No original media is used by CI.

The media preview reports native audio preparation, playback, pause, completion, or decoder failure. Folder picking suggests the local Downloads directory through the external-storage provider; the emulator script accepts differently capitalized system controls and can open Downloads explicitly when the initial location is ignored.

The media smoke test now also uses FFmpeg with libmp3lame to create a short synthetic MP3, selects it from the same local Assets tree, enables audio, and waits for the `Playing audio` status from Android MediaPlayer before checking the mute control. This verifies decoder/start state, not sound output on a listener's physical device. A missing synthetic UI label is emitted as a GitHub Actions error annotation to help isolate picker or playback failures.

### Prepare private originals for stage 4

```sh
python3 wasteland-android/prepare_assets.py wasteland-android/local-story/Assets \
  --archive google_drive/events.zip --audio google_drive/ghost_town.mp3
```

Supply any authorized local ZIPs or audio files, and choose a new output directory. The tool preserves the original `img/<archive>/<image>` and `audio/<track>` layout, refuses traversal, symlinks, duplicates, and oversized extraction, and publishes the tree only after successful staging. Select that folder in the app. Keep the prepared directory out of the repository. The opening uses `img/events/cover.png` and `audio/ghost_town.mp3`.

When the provider offers persistent read access, the preview remembers the last successfully imported story URI and selected Assets tree. After restarting the app, **Open last imported pack** starts the story from its entry without picking files again. This does not save gameplay state. Providers without persistent grants work only in the current session. The smoke test restarts the process and verifies that a previously selected synthetic image is still readable.

Imported HTML headings are now shown in native Compose typography instead of flattened into the same paragraph style. The app still does not execute arbitrary markup or load remote media. CI annotates key Gradle diagnostics when a build fails before test result files exist.

To add the original offline cover and opening music checks to the private Android smoke, stage `events.zip` and `ghost_town.mp3` into a fresh directory, turn off Wi-Fi and mobile data on the test device, then pass the staged Assets directory:

```sh
python3 wasteland-android/prepare_assets.py --archive google_drive/events.zip \
  --audio google_drive/ghost_town.mp3 wasteland-android/local-story/staged/Assets
bash wasteland-android/smoke-test.sh path/to/debug.apk \
  wasteland-android/local-story/story.json wasteland-android/local-story/staged/Assets
```

The script copies only the two original media files needed for the opening, asks you to select the local folder, and checks image rendering and playback state before continuing to character creation. Confirm audible output on the device separately.

The [API 35 smoke run for `601c172`](https://github.com/djassemb00/LORD-OF-MYSTERY-/actions/runs/50841506638) passed in airplane mode. It covers synthetic image loading, the missing-image label, audio start and return from the background, and reuse of document grants after process restart. It does not certify playback of the original files.

For a phone-only UI acceptance walkthrough, see [the Arabic offline checklist](ANDROID_OFFLINE_CHECK_AR.md).
