# مِداد 2 — how the parts fit (internal)

Package root `ly.emad.midad`. Java only (no Kotlin/Compose), minSdk 30, targetSdk 34. Our own code and art only:
never copy code, images, fonts, sounds, icons, the name or links of the app we study. Specs: /home/claude/work/spec/*.md (local notes, never committed).

## Areas and owners (each area edits only its own package + files listed)
| area | package / files | builds |
|---|---|---|
| kb | `kb/*`, `MidadIME.java`, `Store.java`, `Dict.java`, `Text.java`, assets dict_*.txt | IME service, key view, layouts, preview/long-press popups, top bar (suggestions ⇄ toolbar ⇄ panel header), one-hand/split/floating/resize/ios bar, gestures, haptics/sound, bank-app switching + "return" notification, pages key_order & toolbar |
| theme | `theme/*`, assets under `assets/themes/` | KTheme implementation, all 131 themes, effects & animated backgrounds, gallery (Home tab), appearance/motion/fonts/emoji-style/editor pages, .kbtheme import/export, undo history "ثيمتي" |
| app | `app/*`, `core/AppIcons.java`, `MainActivity` (in app/) | app shell (4 tabs, floating bottom bar), app style, Page/Pages implementation, onboarding card, the whole settings tree and all pages not owned by others, backup/restore/reset, sync via file, requests (local), developer tab (ours) |
| tools | `tools/*` | 39-tool catalogue + icons, panels: emoji, clipboard (+folders, smart actions), text edit, trackpad, date/time, calculator, quran, athkar, decorate (zakhrafa), secret message, reply templates, find & replace, quick row, app profiles, languages picker, themes quick picker; pages clipboard, shortcuts, decorate, reply_templates, app_profiles, quick_row |
| smart | `smart/*` | translate (google free endpoint → cloud key → ML Kit on-device), scan_text (ML Kit OCR + tesseract Arabic), handwriting (ML Kit digital ink), ai (6 providers, actions, about me), voice (system + AI voice), media (stickers & GIF maker, my_stickers), passwords (vault + autofill service), read_aloud (TTS); pages translate, ai, ai_voice, voice, passwords, my_stickers |
| core | `core/Host.java`, `core/Prefs.java` | shared, do not change signatures (you may add methods only after asking the integrator) |

Shared files only the integrator edits: AndroidManifest.xml, app/build.gradle, res/xml/*. Put what you need there in your report
(permissions, activities, services, dependencies).

## Rules
- Prefs: `core.Prefs` (file "settings"), keys and defaults exactly as in the spec (original key names). Both the reader and the settings page must use the same default.
- Settings pages: build them with `app.Page` rows and register with `app.Pages.register(id, title, builder)` inside your area's
  `registerPages()`. Page ids used across areas: appearance, motion, fonts, emoji_style, theme_editor, suggestion_colors, theme_schedule (theme);
  key_order, toolbar (kb); clipboard, shortcuts, decorate, reply_templates, app_profiles, quick_row (tools); translate, ai, ai_voice, voice,
  passwords, my_stickers (smart); everything else (app).
- Theme colours in panels: use `host.theme()` fields; panels draw on a transparent background over the keyboard background.
- Tools are opened with `tools.Tools.open(id, host)`; tools delegates smart ids to `smart.Smart.open(id, host)`.
- No network at keyboard start. Network only on user action (translate, AI, downloads).
- UI text: Arabic, the same wording as the spec where it is a label; RTL everywhere.
- Every area compiles locally with: `javac -d /tmp/x -cp ~/tools/android-all-34.jar $(find app/src/main/java -name '*.java')`
  (smart's ML Kit / androidx code is checked on CI only — keep it in separate classes).
