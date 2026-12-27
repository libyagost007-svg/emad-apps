# مِداد 3.0 — clean rebuild with ONLY the owner's features

Package `ly.emad.midad`, IME service class **`ly.emad.midad.MidadIME`** (same as 2.x so the phone keeps it as the default keyboard after
the update), versionCode 6 / versionName "3.0", minSdk 30, targetSdk 34. Java only, no AndroidX. All UI text Arabic (Libyan-friendly,
short). Settings file `midad3` (see `core/Prefs.java` — the ONLY settings keys; add a key there if you truly need one and say so).
Old 2.x code is NOT in this tree. You may read the 2.x sources at `/home/claude/emad-apps` (branch midad-dev, `app/src/main/java/ly/emad/midad/`)
for proven algorithms, but write clean code for 3.0; never pull in a 2.x feature that is not listed below.

## Feature list (exactly these, nothing else)
1. Default layout = `kb/Defaults.java` (his screenshot): number row, Arabic rows with corner symbols, bottom row ?123 · ـَ · - · space · . · ؟ · ↵.
   Corner symbols (setting `symbol_hints`) are typed by long-press: popup shows hint first then `pops`; slide to choose, release types.
2. Key editor (app): move any key to any place in any row of any page by dragging; add a row; add a key (letter/text or command);
   delete a key; per-key width, height, text size, key colour, text colour; long-press list: add, remove, reorder; tap command and
   long-press command from `Cmd.EDITABLE` (copy, paste, cut, select all, select word, text menu, tashkeel, number pad, symbols, …);
   reset to default. Edits show at once on the live test keyboard; nothing reaches the real keyboard until «حفظ».
3. Tashkeel key like iPhone: tap types fatha «َ»; long-press opens all harakat: َ ً ُ ٌ ِ ٍ ْ ّ (and ـ tatweel), slide-to-choose.
4. Space long-press (setting `lens`): a magnifier lens shows the text around the cursor; sliding left/right moves the cursor one
   character per step (~ 1/3 key width); sliding while the finger is above the space bar (moved up into the keys) moves word by word.
   Lift = lens hides; nothing is typed. A key with long-press `k:text_menu` (or a tap command) opens the text menu: تحديد الكل،
   تحديد كلمة، نسخ، قص، لصق.
5. Number row on/off (`number_row`). Language switch (`lang_switch`): swipe on space left/right (swipe = horizontal move > 1.2 key
   widths without the long-press lens), and/or a key with `k:lang`. The space shows the language name with ‹ › when swipe is on.
   Transition effect `lang_effect` (slide/fade/flip/none) with speed `lang_speed`.
6. Clipboard panel: items newest first; pinned items section; the newest copy («آخر نسخ») shows ABOVE the pinned ones until it is
   pasted, then it drops into the normal order; pin/unpin; reorder pinned by drag; delete; items older than `clip_keep` disappear;
   at most `clip_max` unpinned items (the oldest is overwritten); recent screenshots show in the clipboard (`clip_screens`) and tapping
   one sends the image (Editor.commitImage) or, when the field can't take images, says so.
7. Emoji panel with categories + recents; emoji style choice `emoji_style` (system, noto, twemoji, openmoji, fluent, blob — font
   downloaded on first pick, from the URLs in 2.x `theme/EmojiStyles.java`; iPhone/WhatsApp styles are NOT offered).
8. Suggestions bar: Arabic + English dictionaries (`assets/dict_ar.txt`, `dict_en.txt`), Libyan words (`assets/dict_ly.txt`, column 3
   e/w/b) when `ly_east`/`ly_west`, number of suggestions `sug_count`; custom phrases (`phrases`): typing the shortcut shows the phrase
   first, tapping replaces the shortcut with the phrase.
9. Speeds and effects: preview popup on/off + appear speed (`preview`, `preview_speed`), long-press delay (`long_ms`), long-press popup
   animation speed + effect (`popup_speed`, `popup_effect`), language switch effect + speed. Floating translate button
   (`float_translate`): right after he copies text anywhere, a small floating button appears (needs «الظهور فوق التطبيقات»);
   tap = translate to `translate_to` with ML Kit, shown in a small card with copy.
10. Live test keyboard in the settings: every change shows at once on a test keyboard docked at the bottom of the settings pages; only
    «حفظ» writes it. Saving asks: «احفظ على «<name>»» (overwrite the profile in use) or «احفظ باسم جديد» (new name). Leaving with
    unsaved edits asks حفظ / تجاهل. Profiles = named full copies of all settings; switch between them.
11. Libyan-aware spelling (`suggest_fix`): offers the right word in the bar, never turning Libyan words into Standard Arabic. Since 3.1.16
    nothing is replaced by itself: space and punctuation leave the word as typed.
12. Prediction from the first two letters that learns (`prefix_learn`): the word he taps for given first letters shows first next time.
13. A key (any key, via the editor; by default long-press ?123 and the «123» key on symbol pages) opens the 4×3 calculator number pad;
    ?123 opens symbol pages with ‹ › between pages; the «أبج» key on every non-letter page goes back to letters.
Also kept: shift/caps for English, delete with repeat, enter action, sound/vibration toggles, premium look (keyboard light grey like
Gboard in light mode, dark in dark mode; app UI dark navy + gold accents like 2.x).
Themes: all 2.x built-in themes (package theme/, setting `theme`), picked in a gallery; a key's own colours win for that key.
Key height is NOT editable (owner's call decision). Phrases: his own shortcuts only, prefilled «الس» → «السلام عليكم ورحمة الله وبركاته».
NOT in 3.0: theme editor, toolbar tools, AI, translation panel, voice, OCR, stickers, GIFs, vault/autofill, zakhrafa, glide typing,
one-handed/floating modes, backup files, requests/developer tabs.

## Architecture and ownership (one owner per package; do not edit other packages — note needed changes in your report)
- `core/Prefs` (base, done). `kb/KeyDef, Cmd, Design, Defaults, Editor, Panel, PanelHost`, `text/Suggester` (base, done — do not change
  signatures; if you must, say so in your report).
- **CORE agent** — `MidadIME.java`, `kb/*` rest: `Keyboard` (engine + root view), `KeyboardView` (draw + touch), `Popups` (preview and
  long-press popup with speeds/effects), `Lens`, `SugBar`, `TextMenu` panel, `Look` (colours), `TestOut` (test files). Manifest, res.
- **TEXT agent** — `text/*`: `Suggest implements Suggester` (+ dictionary loading, Libyan, phrases, autocorrect, prefix learning, user
  words; learned data in files dir `learn.json`), JVM unit tests in `app/src/test/java/ly/emad/midad/text/`.
- **CLIP agent** — `clip/*`: `ClipStore` (persist in files dir `clip.json`), `ClipPanel implements Panel`, `Screens` (MediaStore
  screenshots), `CopyBubble` (floating translate button + card, ML Kit `Translator`); `emoji/*`: `EmojiPanel implements Panel`,
  `EmojiData` (assets/tools/emoji.txt), `EmojiFonts` (styles download + Typeface). JVM tests for ClipStore ordering rules.
- **APP agent** — `app/*`: `MainActivity` (setup steps: enable + choose keyboard, test field), settings pages, `KeyEditor`, `LiveDock`
  (test keyboard = a real `kb.Keyboard` with an EditText-backed `Editor` and the draft `Src`), `Draft` (unsaved edits; implements
  Prefs.Src reading draft first), `Profiles`, `Ui` kit.
- **TEST agent** — `.github/suite.py`, `.github/kb.py`, `.github/ui.py` (adapt), `.github/smoke.sh`.

## Public API between packages (exact)
```java
// kb.Keyboard — the whole keyboard (keys + bar + panels). Used by MidadIME and by app.LiveDock.
public Keyboard(Context ctx, Editor editor, Prefs.Src src, ly.emad.midad.text.Suggester sug, boolean live)
public View view();                         // root view to put in the IME window / dock
public void start(EditorInfo info);         // a field got focus (null for the dock)
public void finish();                       // field lost focus
public void reload();                       // settings or design changed: rebuild from src (keeps the page/language)
public void setSrc(Prefs.Src src);          // dock: swap the source (draft) and reload
public void selectionChanged(int oldS, int oldE, int s, int e); // from onUpdateSelection / the dock EditText
public void destroy();
public static Design design(Prefs.Src src); // the design in use (Design.load(src.s(Prefs.DESIGN, "")))
// kb.KeyboardView is internal; the editor draws with kb.KeyboardView.preview(...) — see below.
public static KeyboardView.preview(Context c, Design d, String page, Prefs.Src src): View  // static, non-interactive drawing
// KeyboardView exposes for the editor: List<RectF> keyRects() + List<KeyDef> keys() for the page shown.

// clip
public ClipPanel(PanelHost h)   // implements Panel, id "clipboard"
public static void ClipStore.onCopied(Context c, String text)      // called by MidadIME's clipboard listener
public static void ClipStore.onPasted(Context c, String itemId)
public static void CopyBubble.onCopied(Context c, String text, Prefs.Src src)  // shows the floating button if enabled + allowed
// emoji
public EmojiPanel(PanelHost h)  // implements Panel, id "emoji"
public static Typeface EmojiFonts.typeface(Context c, String style) // null = system
public static void EmojiFonts.download(Context c, String style, Runnable done)
// text
public Suggest(Context c)      // implements Suggester; loads dictionaries on a background thread
```

## Test files (written by kb.TestOut on every change; the TEST agent reads them)
Directory: `getExternalFilesDir(null)` = `/sdcard/Android/data/ly.emad.midad/files/`. Each write also logs
`Log.i("MidadTest", kind + " " + seq + " " + base64(utf8 content))` (kind keys|state) for when files can't be read.
Only the real keyboard (MidadIME) writes keys.tsv/state.tsv; the dock writes `dock_keys.tsv`/`dock_state.tsv` in the same format.
- `keys.tsv`: one line per visible key: `name \t cx \t cy \t w \t h \t id \t bg \t fg \t textPx \t label`
  - name = the typed text for text keys (shifted when shift is on), or Arabic command name from `Cmd.name` (حذف, إدخال, مسافة,
    شفت, الرموز, لوحة الأرقام, الحروف, التالي, السابق, التشكيل, تبديل اللغة, نسخ, لصق, …). cx, cy, w, h in SCREEN pixels.
    bg/fg = ARGB ints actually used to draw; textPx = label text size in px.
- `state.tsv` lines `key value`:
  `panel keyboard|clipboard|emoji|text_menu`, `lang ar|en`, `page ar|en|sym1|sym2|sym3|numpad`, `shift 0|1|2`, `numrow 0|1`,
  `design <name>`, `lens 0|1`, `cursor <selStart>`, `popup <c1> <c2> …` while a long-press popup is open (choices in order),
  `preview <text>` while a preview shows, `sug <text> <cx> <cy>` per suggestion shown (in order), `effect <lang_effect> <ms>` last
  language transition, `long_ms <n>`, plus panel lines from PanelHost.stateLines (clip: `clip <i> <cx> <cy> <pinned 0|1> <latest 0|1> <text>`,
  `clip_img <i> <cx> <cy>`; emoji: `emoji_style <s>`, `emoji <ch> <cx> <cy>` for the first 30 visible).
- App editor writes `editor.tsv` (screen coords of every key in the editor canvas: `id \t page \t row \t index \t cx \t cy \t w \t h`)
  and `editor_state.tsv` (`page <p>`, `selected <id>`, `dirty 0|1`) whenever its layout changes.

## Test plan highlights (TEST agent)
Every feature above end to end on the emulator through adb (input tap/swipe/motionevent, uiautomator dumps, the test files),
with extra depth on the key editor: drag a key to another row and another position → real keyboard after «حفظ» has it there and
typing it types it; add row + add key + width/height/text size/colours → keys.tsv geometry/colours match; long-press list add/remove/
reorder → popup order; command keys copy/paste/cut/select all/select word work in a field; tashkeel; numpad; symbol pages ‹ ›;
lens moves cursor; language swipe and key; clipboard rules; phrases; autocorrect Libyan-safe; prefix learning; speeds change
measurable values (state lines). CONFLICT tests: after heavy edits (moved keys, new rows, number row off/on, language switch,
symbols/numpad round trips, lens, popups, clipboard paste, suggestions) everything still types the right text.
