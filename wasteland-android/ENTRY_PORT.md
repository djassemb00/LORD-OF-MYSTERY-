# Original entry: native port checklist

Source inspected: Wasteland Lewdness 0.78.0, SugarCube 2.37.3. The source is local and not committed. Reproduce the audit:

```sh
python3 wasteland-android/inspect_story.py --entry-links --passage 1 --passage 23 'google_drive/Wasteland Lewdness.html'
```

| ID | Entry behavior | Native follow-up |
| --- | --- | --- |
| 1 | Start: main button to 23, plus links to Credits (2) and FAQ (554). Sets hunger and thirst to 20 on entry. | Render three native controls. Apply the initialization as a passage-entry action, not as a Compose recomposition side effect. Resolve cover image from `Assets/img/events/cover.png`. |
| 23 | Character creation. Static audit: 7 textbox calls, 14 link calls, 12 conditionals, 32 assignments and 31 dynamic replacements. | Map form bindings, defaults, and validation from the original. Use typed state and derived values rather than reproducing DOM replacements. |

Passage 1 also conditionally switches to a looping `ghost_town` audio track; the audio guard is distinct from navigation. The track needs to be resolved from the original audio declarations and copied from Assets before testing playback. Macro counts are approximate, count occurrences rather than runtime actions, and do not establish branch parity.

The Kotlin module now includes a partial start screen and the character attribute allocator. Appearance and the next survival settings passage (1948) are wired; the survival choice is saved but has no gameplay effects yet. Trait selection (290), character summary (291), and a partial Tower City opening (5) are wired. Credits, FAQ, audio, and the next prologue passage are not wired. Compare initialization, form edits and navigation against the browser original before claiming that the entry has been ported.

Prologue passages 7 and 8 now have native summaries and transitions. Entering 7 activates the two introductory quests. Entering 8 stores the starting items and advances the clock 90 minutes. Continuing applies the original 20-point clamped health loss, advances the clock another 500 minutes, and shows a partial walking screen. Transition effects are persisted with the destination. The clock currently only updates time/day; it does not simulate the original widget's survival or other gameplay side effects. Read-only quest and inventory panels show stored objectives and gear. Item use, trading, and quest completion are not yet implemented.

The inventory now supports drinking from the starting canteen. It applies the original unfiltered 20–30 healing (clamped), subtracts 30 thirst, and advances the fill level by one step. Later filters and perks are not ported. `:wasteland-android:testDebugUnitTest` includes focused canteen tests.

Passage 21 now offers the initial encounter choices, with Keen Sense 6 for spotting details, Dexterity 6 and Keen Sense 7 for hiding, and equipped-weapon gating for the out-of-range shot. The wait and hide paths currently stop before their follow-up decisions. The defeat path can restore pre-defeat health and return to the encounter. Current checks use creation stats, not yet the original survival modifiers.

Two encounter paths now reach the road to Nogas: staying hidden after the successful check, or escaping after the run-away Constitution check (7+). The run applies the original 50 damage; the unsupported failed-run continuation is marked in the UI. The road sets the clock to 01:50 on the next day. Other branches and arrival at Nogas are not wired.

The supported prologue paths now reach Nogas via the 06:10 dawn scene, the Keen Sense 5 arrival check, and Frank's first conversation. All three name responses are selectable; only the real-name response sets the original recognition flag. The bar and town can be revisited without replaying the introduction. Trading, town activities, and follow-up conversations are not wired.

Nogas Bar supports Frank's CPU and missing-parents conversations (five minutes each), standard-price water refills (3 g), and meals (5 g, 15 minutes). Purchases store the receipt and state together to prevent reapplying a purchase after relaunch on the receipt screen. Moonshine, town discounts, advanced perks and the full time widget are not ported.

Johnny's shop now observes the original 07:00–23:59 opening window. The bar supports waiting 60 minutes at a time. The native shop stocks a subset at original prices (pipe gun, 12-gauge shells, canned tuna and soup), and saves balances and stock together. Selling, consuming these new food items, and the rest of the catalog are not yet wired.

Canned tuna and tomato soup can now be eaten from Inventory. One can is consumed per action; original healing ranges are 30–40 and 25–35 respectively, with hunger reduced by 15 for either. Health, hunger, and thirst are visible in prologue and town, with survival readings hidden when disabled. Time-driven meter increases and the gourmet perk are not ported.

The supported clock transitions now apply an approximation of PassageFooter's 480-minute survival alarms: a due alarm adds 4 hunger and 10 thirst once per clock update, with the next timer initialized on a subsequent update. Effective encounter stats use the original below-20 and at-least-80 boundaries, and a clock tick reaching 100 sets health to zero. This does not emulate all PassageFooter hooks or add a general survival defeat screen.

Fatal survival status now stops normal navigation and offers restoration from the latest local checkpoint, if any. Checkpoints capture the full current preferences at the supported autosave passages (Tower City, initial encounter, and successful hide/run endings); restoring recreates the activity without replaying entry effects. Restart requires confirmation and clears both local saves. These are native saves, not SugarCube save imports.
