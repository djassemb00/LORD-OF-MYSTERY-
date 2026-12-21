# Glossary — Monster Girl Encounters (EN → Arabic)

Bilingual term sheet used consistently across all 825 keys of `data/ar_sa.csv`.
Grammar conventions: masculine singular address as in the English source, the
player referred to as «أنت», game counters and currency kept in Latin digits
(«100 G», «LV 1», «EPP: 0»).

## Core gameplay terms

| English | Arabic (logical) | Notes |
|---|---|---|
| Exhaustion | الإجهاد | the resource pumped into monsters; also `stat_total_exhaustion` = «إجمالي الإجهاد الملحق» |
| Exhaustion per pump (EPP) | الإجهاد لكل ضخة (EPP) | Latin acronym kept inside the Arabic sentence |
| Pump / to pump | الضخ / ضخ | verb «يضخ»; «عند الضخ» = "on pump" trigger line (colour tag kept around the whole clause) |
| Arousal | الإثارة | |
| Gold | الذهب | currency suffix `' G'` stays Latin (dynamic string, untranslated) |
| Item | العنصر / عناصر | plural «عناصر» throughout |
| Inventory | المخزون | |
| Tile (inventory slot piece) | القطعة | `type_tile` = «قطعة» |
| Buff | التعزيز | `type_buff` = «تعزيز» |
| Encounter | اللقاء | `stat_random_encounters` = «لقاءات عشوائية خضتها» |
| Elite (battle) | نخبة | «معارك نخبة» |
| Boss | الزعيم | |
| Life (hearts) | الحياة | «يستعيد حياة واحدة» |
| Shop | المتجر / متاجر | `stat_shops` = «متاجر دخلتها» |
| Reroll | إعادة التدوير | shop reroll button and trigger colour |
| Chance | الفرصة | percentages stay «50%» with Latin digits |
| Luck | الحظ | shop legend |
| Fairy | الجنية / جنيات | `stat_fairies` = «جنيات زرتهن» |
| Battle | المعركة / معارك | |
| Floor / level (run progress) | المستوى | `standard_mode_description`: «عبر 10 مستويات» |
| Run (a play-through) | الجولة / اللعب | context-dependent, see keys |

## Rarity

| English | Key | Arabic |
|---|---|---|
| Common | `rarity_common` | عادي |
| Uncommon | `rarity_uncommon` | غير عادي |
| Rare | `rarity_rare` | نادر |
| Legendary | `rarity_legendary` | أسطوري |

## UI labels

| English | Key | Arabic |
|---|---|---|
| Start | `start_button` | ابدأ |
| Collection | `collection_button` | المجموعة |
| Settings | `settings_button` / `settings_label` | الإعدادات |
| Quit | `quit_button` | خروج |
| Combines: | `combines_with` | يدمج مع: |
| Drag Here to Sell | `drag_to_sell` | اسحب هنا للبيع |
| Overall Volume | `overall_volume` | مستوى الصوت العام |
| Music Volume | `music_volume` | مستوى الموسيقى |
| Effect Volume | `effect_volume` | مستوى المؤثرات |
| V-Sync | `v_sync` | المزامنة العمودية |
| Fullscreen | `fullscreen` | ملء الشاشة |
| Resolution | `resolution` | الدقة |
| Skip Previously Viewed Dialogue | `skip_already_seen` | تخطي الحوارات المشاهدة سابقا |
| Play Sound in BG | `play_sound_bg` | تشغيل الصوت في الخلفية |
| Disable Side Visuals | `disableGoalVisuals` | إخفاء المؤثرات الجانبية |
| CRT Strength | `crt_strength` | قوة تأثير CRT (Latin acronym kept, reordered visually by BiDi) |

## End-screen statistics

| Key | English | Arabic |
|---|---|---|
| `stat_total_exhaustion` | Total exhaustion dealt | إجمالي الإجهاد الملحق |
| `stat_maximum_pump` | Maximum exhaustion per pump | أقصى إجهاد لكل ضخة |
| `stat_gold_gained` | Gold gained | الذهب المكتسب |
| `stat_gold_spent` | Gold spent at shops | الذهب المنفق في المتاجر |
| `stat_new_items` | New items discovered | عناصر جديدة مكتشفة |
| `stat_new_battles` | New battles discovered | معارك جديدة مكتشفة |
| `stat_normal_battles` | Normal battles entered | معارك عادية خضتها |
| `stat_elite_battles` | Elite battles entered | معارك نخبة خضتها |
| `stat_random_encounters` | Random Encounters entered | لقاءات عشوائية خضتها |
| `stat_shops` | Shops entered | متاجر دخلتها |
| `stat_legendary` | Legendary items obtained | عناصر أسطورية حصلت عليها |
| `stat_fairies` | Fairies visited | جنيات زرتهن |

## Trigger prefixes (rich-text colour tags)

The item descriptions open with coloured trigger clauses. The tag stays around
the whole Arabic clause (including the preposition) so the colon and the colour
run stay attached:

| Tag | English | Arabic clause |
|---|---|---|
| `<color=onpump>` | On pump: | عند الضخ: |
| `<color=enterbattle>` | On entering battle: | عند دخول المعركة: |
| `<color=enterencounter>` | On entering encounter: | عند دخول لقاء: |
| `<color=reroll>` | On reroll: | عند إعادة التدوير: |

## Typographic conventions

- **Punctuation**: Arabic question mark «؟» and Arabic semicolon «؛» are
  recognised by the patched sentence-end detector (`dialogue_text.lua`), so
  typewriter pauses work at the end of Arabic sentences. Ellipsis is «...».
- **Digits**: Western Arabic numerals (0–9) everywhere; the BiDi engine keeps
  number runs LTR inside RTL sentences (e.g. «10 مستويات», «+15%»).
- **Latin words** (EPP, CRT, `... G`, `LV`) stay Latin; UBA reorders them
  correctly inside the sentence.
- **Guillemets** «» replace the original 《》/》 in the shaped output (see
  `tools/build_csv.py` `CHAR_MAP`), since ar.ttf has no CJK brackets.
- **Shape at build time**: the CSV stores shaped presentation forms
  (U+FE70–U+FEFF, U+FB50–U+FDFF) in **logical** order; the runtime
  (`data/scripts/arabic_rtl.lua`) wraps and reorders per display line. Never
  reorder in the CSV.
- **Inline tags** (`<color=…>`, `</color>`, `<pause=…>`, `<var=…>`, `\n`) are
  preserved verbatim and always sit on word boundaries, never inside a shaped
  word (the shaper cannot join across tags).
