# Monster Girl Encounters — Arabic (ar_SA) patch

Arabic localisation of **Monster Girl Encounters** (LÖVE 11.5 fused `MGE.exe`):
a complete, drop-in 825-key translation plus a minimal set of engine patches
for correct Arabic display (RTL reordering, Arabic font, language activation,
sentence-end punctuation, mirrored UI alignment).

```
mge-ar/
├── pkg/MGE_ar.exe            ready-to-run patched game (Windows, LÖVE 11.5 fused)
├── patch/game/               overlay files (copy over the extracted game dir)
│   ├── conf.lua
│   ├── data/ar_sa.csv        shaped-logical Arabic translation (825 keys, UTF-8 BOM)
│   ├── data/fonts/ar.ttf     DejaVuSans (Arabic + Latin coverage)
│   ├── data/scenes/{main,tooltip,simple_tooltip,end_screen_item}.json
│   ├── data/scripts/arabic_rtl.lua
│   ├── data/scripts/init.lua
│   ├── data/scripts/dialogue/dialogue_text.lua
│   └── engine/components/text.lua
├── translations/
│   ├── batch1..8.json        translation source (logical, unshaped) — edit these
│   ├── ar_sa.csv             built deliverable (shaped, logical order)
│   └── glossary.md           term sheet + typographic conventions
├── tools/
│   ├── build_csv.py          batch*.json -> ar_sa.csv (shaping + tag validation)
│   ├── make_files.py         generates patch/game from the pristine game + CSV
│   ├── pack_exe.py           repacks LÖVE fused MGE.exe -> pkg/MGE_ar.exe
│   ├── test_patch.lua        runtime harness (LuaJIT via lupa)
│   ├── run_test.py           runs test_patch.lua with the venv
│   ├── mock_render.py        FreeType-based LÖVE text/layout mock renderer
│   └── preview_scenes.py     renders EN/AR preview PNGs to work/
├── original/                 extracted en_us.csv / en_us.json for reference
└── work/                     preview renders + scratch
```

## Install / run

**Option A — just play.** Run `mge-ar/pkg/MGE_ar.exe`. It is the original
`MGE.exe` with the same LÖVE 11.5 runtime prefix and a repacked game archive
(original 1537 entries + 3 new files, 6 patched files).

**Option B — patch your own copy.** Extract the game directory from your
`MGE.exe` (the archive starts at byte `0xA400`) or use an unpacked source
build, then copy the overlay over it:

```sh
cp -r mge-ar/patch/game/. <your_game_dir>/
```

The game then always starts in Arabic (the language is selected in
`data/scripts/init.lua`). To get English back, restore the original
`data/scripts/init.lua` (and, optionally, the original scene JSONs).

## What is patched, and why

| File | Change |
|---|---|
| `data/scripts/init.lua` | registers `ar_sa` (`data/ar_sa.csv`), calls `setLanguage('ar_sa')` on every sandbox creation, and replaces both default font slots (12 px / 20 px) with `data/fonts/ar.ttf` — the bundled pixel fonts `12.ttf` / `20.ttf` contain **zero** Arabic codepoints. |
| `conf.lua` | `defaultFont` → `ar.ttf`; window title in Arabic («لورد الغامض: Monster Girl Encounters», Lua byte escapes so the file stays ASCII). |
| `engine/components/text.lua` | RTL path in `_refreshVisibleText`: for text containing Arabic it builds the display segments (wrap → per-line UBA reorder → colour runs + typewriter hiding) via `arabic_rtl.lua` and calls `Text:setf(segments, wrap, alignment)`. Non-Arabic (pure ASCII/Latin) strings take the untouched original path. |
| `data/scripts/arabic_rtl.lua` | New module: UTF-8 codec, UBA subset (W2–W7, N1/N2, I1/I2, L2 reorder, L4 mirroring), line wrapping with LÖVE glyph advances (`Font:getWidth` / `getKerning`), and colour-run preserving visual ranges. |
| `data/scripts/dialogue/dialogue_text.lua` | `_isEndOfSentence` also accepts the Arabic question mark `؟` (U+061F) and semicolon `؛` (U+061B), so the typewriter pauses at Arabic sentence ends. |
| `data/scenes/*.json` | Static RTL alignment mirroring: dialogue box text/shadow → right; tooltip name → right, limit → left, rarity → right, sub-type → left, description → right; simple tooltip → right; end-screen row title → right, amount → left. Centred nodes (`ha: center`), the HUD counters (`coin`, `level`, `EPP: 0` — pure ASCII), settings labels, shop percentages and the ASCII arrows are left untouched. |
| `data/ar_sa.csv` | 825/825 keys translated, shaped (Arabic presentation forms) but in **logical** order; runtime reorders per line. |
| `data/fonts/ar.ttf` | DejaVuSans (759 KB), covers Arabic presentation forms + Latin/Latin-1. |

### How RTL text is rendered

`love.graphics.newText` / `Text:setf` have no bidi engine in LÖVE 11.5, and
LÖVE's own `getWrap` does not know about Arabic word spaces. The patched text
component therefore:

1. takes the logical codepoints of the parsed (rich-text) runs,
2. wraps them into lines with `arabic_rtl.wrapRanges` using the active font's
   advances (`font:getWidth` + `font:getKerning`),
3. reorders each line visually with `arabic_rtl.visualRange` (UBA, base level
   RTL; digits kept LTR inside RTL, mirrored brackets),
4. rebuilds the coloured-string list in visual order, keeping each character's
   original colour and typewriter visibility (`maxVisibleCharacters` counts
   logical characters), with `\n` between lines,
5. hands the finished visual lines to `Text:setf(segments, wrapWidth, align)` —
   LÖVE then does the ordinary per-line alignment, so `left`/`center`/`right`
   in the scene JSONs mean exactly what they do for English.

Dynamic ASCII strings that are built in Lua rather than looked up in the CSV
(`'EPP: '`, `'LV '`, `' G'`, `'%'`, `' / '`) pass through the non-Arabic path
unchanged; UBA keeps them readable next to Arabic text.

## Rebuilding from source

```sh
# 1) regenerate the CSV from the editable JSON batches (needs arabic_reshaper)
python3 mge-ar/tools/build_csv.py

# 2) regenerate the overlay from a pristine game directory
python3 mge-ar/tools/make_files.py --pristine /tmp/mge/game --out mge-ar/patch/game

# 3) run the runtime harness (LuaJIT via lupa; 0 failures expected)
python3 mge-ar/tools/run_test.py

# 4) render EN/AR preview PNGs to mge-ar/work/ (needs freetype-py + Pillow)
python3 mge-ar/tools/preview_scenes.py

# 5) repack the executable
python3 mge-ar/tools/pack_exe.py --pristine /tmp/mge/game --patch mge-ar/patch/game \
        --exe /path/to/MGE.exe --out mge-ar/pkg/MGE_ar.exe
```

`build_csv.py` needs `arabic_reshaper`; `mock_render.py` / `preview_scenes.py`
need `freetype-py` and `Pillow`; `run_test.py` needs `lupa` (LuaJIT). The
patch generator itself is pure standard-library Python.

## Verification done

- **Coverage**: 825/825 keys; key set, tag multiset and nesting validated
  against `en_us.csv`; real newlines and `\n` escapes preserved (27 keys).
- **Font coverage**: 0 CSV codepoints missing from `ar.ttf`; 141 presentation
  form codepoints used; kerning/GPOS/GSUB present.
- **Runtime harness** (`tools/run_test.py`): loads the real patched
  `text.lua` + `arabic_rtl.lua` + `translator.lua` under LuaJIT with stubbed
  LÖVE; checks scene-JSON alignments, wrap limits, typewriter hiding, ASCII
  pass-through, literal-newline keys and BiDi samples (`100 G` → `G 100`,
  `EPP: 12` unchanged, …).
- **Layout measurements** (FreeType, ar.ttf): dialogue box ≤ 4 lines at 20 px
  in 395 px; tooltip names ≤ 108 px in 203 px boxes; settings labels ≤ 161 px
  in 182 px boxes; end-screen stat labels ≤ 146 px in 230 px boxes.
- **Mock renders**: `work/preview_{main,tooltip,simple_tooltip,cutscene,title,settings,shop}_{ar,en}.png`.

## Known limitations

- The real game cannot be launched in this sandbox (no LÖVE runtime / display);
  rendering is verified with the LuaJIT harness plus a FreeType LÖVE-layout
  mock, not a live screenshot.
- Latin-script names (e.g. the window title's "Monster Girl Encounters") stay
  Latin by design.
- Typewriter reveal is character-count based, so it advances in units of the
  shaped glyphs (one per logical character), not per display syllable.
- Numbers keep Western digits; no Arabic-Indic digit substitution.
