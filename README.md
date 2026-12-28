# ViTranslate

Live conversation translator for Android. Two people who share no language talk normally and each reads and hears the other in their own language, **fully offline by default**.

It follows the build plan *Live conversation translator: build plan*. This repository has **Phase 1 (MVP)** and **Phase 3 (polish and online)**, plus Taiwan Mandarin (from Phase 2) and self-updates:

| Phase 1 item in the plan | Where it is |
|---|---|
| Push-to-talk buttons, one per side | `ui/conversation/ConversationScreen.kt`, `pipeline/ConversationEngine.kt` |
| 11 languages: English, Hindi, Taiwan Mandarin (Traditional characters), Japanese, Korean, Spanish, French, German, Italian, Arabic, Thai | `core/Language.kt`, `models/ModelCatalog.kt`, `core/ChineseScript.kt` |
| Split-screen captions, top half turned 180°, "translating" notice facing the other person | `ui/conversation/ConversationScreen.kt` |
| ML Kit translation, system voices | `translate/TextTranslator.kt`, `tts/Speaker.kt` |
| Transcript saved, replay per line, export to text | `data/`, `ui/history/` |
| In-app updates from GitHub releases | `update/`, `.github/workflows/release.yml` |

| Phase 3 item in the plan | Where it is |
|---|---|
| Online mode through a Node relay to Gemini Live Translate, one provider interface | `relay/`, `render.yaml`, `online/RelayClient.kt`, `pipeline/ConversationEngine.kt` |
| Code-mix fallback (Hinglish) through Sarvam | `relay/src/providers/sarvam.js`, Settings → Online mode |
| Kokoro natural English voice, on-device | `tts/KokoroVoice.kt`, `tts/VoiceRouter.kt` |
| Phrase cards: type, translate, show full screen, save | `ui/phrases/`, `data/PhraseDao.kt` |
| Export all conversations | `ui/history/HistoryScreen.kt`, `data/TranscriptExport.kt` |
| Models by phone tier | `core/DeviceTier.kt`, `models/ModelCatalog.kt`, `pipeline/SlowRecognitionAdvisor.kt` |

## Screens

| Conversation | Setup | History | Settings |
|---|---|---|---|
| ![](docs/screenshots/conversation-light.png) | ![](docs/screenshots/setup-light.png) | ![](docs/screenshots/history-light.png) | ![](docs/screenshots/settings-light.png) |
| ![](docs/screenshots/conversation-dark.png) | ![](docs/screenshots/setup-dark.png) | ![](docs/screenshots/history-dark.png) | ![](docs/screenshots/settings-dark.png) |

| Online mode | Hands-free | Phrase cards | Phrase shown to them | Language menu |
|---|---|---|---|---|
| ![](docs/screenshots/conversation-online-light.png) | ![](docs/screenshots/conversation-hands-free-light.png) | ![](docs/screenshots/phrases-light.png) | ![](docs/screenshots/phrases-shown-light.png) | ![](docs/screenshots/conversation-language-menu-light.png) |
| ![](docs/screenshots/conversation-online-dark.png) | ![](docs/screenshots/conversation-hands-free-dark.png) | ![](docs/screenshots/phrases-dark.png) | ![](docs/screenshots/phrases-shown-dark.png) | ![](docs/screenshots/conversation-language-menu-dark.png) |

| Home | Text translation | Camera translation | Tapped translation and explanation | All text | Settings: Speech | Settings: Online | Settings: About |
|---|---|---|---|---|---|---|---|
| ![](docs/screenshots/home-recent-light.png) | ![](docs/screenshots/home-translated-light.png) | ![](docs/screenshots/camera-live-light.png) | ![](docs/screenshots/camera-selected-light.png) | ![](docs/screenshots/camera-document-light.png) | ![](docs/screenshots/settings-speech-light.png) | ![](docs/screenshots/settings-online-light.png) | ![](docs/screenshots/settings-about-light.png) |

Tap the language name at the top of either half to pick that person's language from a drop-down list; picking the other person's language swaps the sides. The setup screen has the same picker. The phone lies flat between two people. You get the bottom half in blue; the other person reads the top half, turned to face them, in coral. Their translations appear large on your side, and your own words appear small.

The tools (history, status, keyboard, hands-free, settings) sit in one rounded bar between the halves. The talk buttons shrink once the conversation starts, the privacy note shows only before the first line, and new translations appear word by word. Your own lines have a thin edge in your colour, and lines translated online carry a cloud mark. When a translation finishes speaking, a ring pulses on the other person's talk button to show it is their turn. History cards show both languages, the length and the number of lines, and the search box finds words in any line or a language name. Settings are split into Chat, Speech, Online and About tabs. Colours meet WCAG AA contrast, and every icon button has a spoken label.

To regenerate these images (JVM only, no device needed), run `./gradlew :app:testDebugUnitTest -Pscreenshots`.

## How a turn works

```
tap talk ─▶ mic 16 kHz mono (noise suppression) ─▶ Silero VAD ─┐
                    │                                          │ 500 ms of silence after speech,
                    └──▶ recogniser (sherpa-onnx) ──partials──▶ │ a second tap, or 15 s cut
                                                               ▼
              final text ─▶ ML Kit translate ─▶ save line (Room) ─▶ Android TTS
```

* **Voice detection**: Silero VAD through sherpa-onnx; the end-of-turn rule is `speech/TurnEndDetector.kt` (silence length and maximum turn length are in Settings).
* **Recognition**: one recogniser per language, chosen in Settings so models can be compared on your own voice.
  * English: streaming Zipformer (int8, ~72 MB). Words appear as they are spoken. When the other person speaks Hindi, the default is Vosk small Indian English (streaming, int8, ~28 MB): on Indian-accented test sentences it heard "two cups of tea please" where the Zipformer heard "two cups of deep leaves". English from either model gets punctuation and capitals from a small punctuation model.
  * Hindi: Vosk small Hindi (streaming, int8, ~33 MB), writing Devanagari as the person speaks. sherpa-onnx has no ONNX build of it, so `models/` in this repository carries one converted with sherpa-onnx's own exporter (see `models/README.md`). On 60 sentences from the FLEURS Hindi test set its word error rate was 17.3%, against 61.7% for Whisper Small and 135% for Whisper Base, and it ran 17 times faster than Small.
  * Whisper is still offered for Hindi. Told the speech is Hindi, Whisper often writes Urdu or Latin letters, so a Hindi Whisper model is told the speech is Urdu; the app translates that with ML Kit's Urdu model (one more 30 MB download) and shows the speaker Devanagari converted through ML Kit.
  * Whisper is allowed 15 tokens per second of audio, not sherpa-onnx's default of 6, which cut Hindi, Thai and Arabic sentences short; repeated-word loops are removed.
  * Japanese and Korean: SenseVoice Small, the same pack as Mandarin.
  * Spanish, French, German and Italian: Whisper base (tiny on low tier phones).
  * Arabic and Thai: Whisper base, or Whisper small on high tier phones, since base is weak on these two.
  * Taiwan Mandarin: SenseVoice Small (int8, ~230 MB), the plan's pick for Mandarin. Its Simplified output, and ML Kit's, is converted to Traditional characters (Android 10+), and translations are spoken with the phone's zh-TW voice.
  * Whisper tiny, base and small are also offered for any language.
* **Hearing itself**: the mic is closed while the phone speaks. Tapping a talk button while it speaks cuts the voice off and starts listening.
* **Latency**: each of your own lines shows *text / translated / voice* times, measured from the moment you stopped speaking. These are the numbers to check against the plan's targets: captions within 0.5 s, voice within 1.5 s, 2.5 s at worst. They are also logged under the `ConversationEngine` tag.

## Hands-free mode

Tap the ear button in the control bar and neither person needs to tap anything. The phone listens all the time, cuts speech at each pause, and Whisper's language detection decides who spoke: English goes to the English speaker's side, Hindi to the Hindi speaker's. If it hears a language that is neither, it assumes people take turns. The talk buttons still work and override it for one turn. The mic stays closed while the phone speaks, so it never translates itself.

Detection reuses a Whisper model the conversation already has (the European languages use one); otherwise it downloads Whisper Tiny (100 MB), as it does for English and Hindi. On the test clips here, Tiny picked the right language for all 10 languages from 4 s of speech, but only 25 of 30 times from 1 to 2 s, so very short replies ("yes", "ok") can land on the wrong side. Two people speaking the same language can't be told apart.

## Offline translation quality

* The English recogniser writes lower-case words with no punctuation, which ML Kit translates badly. An 8 MB punctuation model now restores sentences and capitals first: "where is the railway station i need to buy a ticket to delhi" becomes "Where is the railway station? I need to buy a ticket to Delhi."
* Text is sent to ML Kit one sentence at a time, since its small on-device models drop or merge parts of long input.

## Online mode

Offline stays the default. Online mode sends speech to Gemini Live Translate through your own small relay, which holds the API keys so they never ship in the app.

1. **Deploy the relay.** On Render, choose *New → Blueprint* and point it at this repository; `render.yaml` creates the `vitranslate-relay` web service from `relay/`. Set `GEMINI_API_KEY` (and `SARVAM_API_KEY` for code-mix). Render generates `RELAY_TOKEN`. The free plan sleeps when idle, so the first connection can take about 30 s. Details and the wire protocol are in [`relay/README.md`](relay/README.md).
2. **Connect the app.** In **Settings → Online mode**, enter the relay address (for example `vitranslate-relay.onrender.com`) and the `RELAY_TOKEN`, then tap **Test connection**.
3. **Use it per conversation.** A cloud button appears in the control bar. Online is off at the start of every conversation; while it is on, both halves show a banner saying speech goes over the internet, and online lines are marked in the transcript and in exports.

While online, the phone still records the turn locally. If the relay fails or takes more than 20 s, the turn is translated offline and the line says why. The relay keeps nothing: it forwards audio, logs only timings and errors, and closes idle connections after 5 minutes.

**Mixed Hindi and English.** With **Mixed Hindi and English** on, Hindi → English turns go to Sarvam (Saaras, code-mix mode) instead of Gemini. Sarvam returns text, so the translation is spoken with the phone's voice.

## Voices and phone tiers

* **Natural English voice**: Kokoro (sherpa-onnx, int8, ~130 MB download) speaks English translations. It is offered on mid and high tier phones only. Kokoro skips words it has no pronunciation for, so the app spells numbers out and falls back to the system voice for any sentence with an unknown word (names, for example). Hindi and Mandarin stay on the system voices: Kokoro's Hindi needs a lexicon sherpa-onnx doesn't ship, and its Mandarin voices are weak.
* **Phone tier** (Settings shows it): low is under 3.5 GB RAM or fewer than 6 cores; high is 7 GB and 8 cores or more. Low tier phones get Whisper tiny for Spanish, French, German and Italian by default, and no Kokoro; high tier phones run the recogniser on 4 threads. After three slow turns in a row (over 2.5 s), the app suggests a smaller model once.

## Home and text translation

The app opens on the Text page. Two big language buttons sit at the top with a swap arrow between them; under them is a large "Translate anything" card. Type, paste or tap the microphone (the phone's own speech input) and the translation appears below as you type, in a gradient card with listen, copy, share, full screen and save-as-phrase-card buttons. Everything is translated on the phone. Under the card, three quick-action tiles open Conversation, Camera and Phrases. Finished translations are kept in a Recent list below them, each tagged with its two languages; tap one to bring it back.

**Explain.** With online mode set up, the translation card has an Explain button. Gemini answers in your own language: what the translation literally says, how it comes across (formal, polite, neutral, casual or possibly rude), tips for saying it, and up to three other ways to say it (more polite, more casual or more natural). Each can be played or copied.

**Travel packs.** The Phrases page has ready-made packs for Taxi, Restaurant, Hotel, Pharmacy, Shopping and Emergency. Open one and every phrase is translated on the phone into the other person's language. Tap a phrase to play it, show it full screen or save it as a phrase card.

A rounded bar at the bottom switches between Text, Conversation (the face-to-face split screen), Camera and History. The menu at the top left holds phrase cards, history and settings.

### Themes

Settings → Theme picks one of six curated themes: Lapis (the default), Midnight, Emerald, Sunset, Rose and Graphite. Each comes in light and dark, and the page shows a small live preview of each one. Light, Dark or Follow phone sets the mode. Screens sit on a soft gradient tinted by the theme, with frosted glass cards. The swap button, the microphone, the selected tab and the translation card use the theme's gradient. The two people in a conversation take the theme's main and second colours.

The launcher icon shows two speech bubbles, 文 and A, on a lapis-to-violet gradient. On Android 13 and later, themed icons use an outline version tinted by the phone.

| Midnight | Emerald | Sunset | Rose | Graphite |
|---|---|---|---|---|
| ![](docs/screenshots/theme-midnight-dark.png) | ![](docs/screenshots/theme-emerald-light.png) | ![](docs/screenshots/theme-sunset-dark.png) | ![](docs/screenshots/theme-rose-light.png) | ![](docs/screenshots/theme-graphite-dark.png) |

### Landscape

Turn the phone on its side and every screen keeps working. The tabs move to a rail on the left, and the Text page puts what you type and its translation side by side. Conversation puts the two people's halves side by side under the toolbar, with the other person's half still turned to face them. The camera's buttons move to a column on the right. History and Settings use a compact title bar. Turning the phone doesn't restart the camera or a conversation; a held camera picture goes back to the live camera, because its translations were placed for the old shape of the screen.

## Camera translation

The camera button in the toolbar opens the camera. Point it at a sign, menu or label and tap the translate button: the picture is taken and held, and each piece of text on it is covered by its translation. Nothing is translated until you tap, and nothing moves or changes while you read. Tap ↻ to go back to the camera.

- **Looks like the sign.** Each translation takes the sign's own background and lettering colours, sits on the lines it replaces and follows tilted text. A menu or price list is translated line by line, so each item lands on its own line; a paragraph is translated whole.
- **Zoom and focus.** Pinch or tap 1×, 2× or 5× for small print; tap the picture to focus. The torch helps with dark menus.
- **Detects the language.** "Auto" (the default) works out each piece's language: the script settles most, and ML Kit's language identifier tells Latin-script languages apart. Text already in your language is left as it is. Pick one language from the menu to read only that.
- **Photos and screenshots.** The gallery button translates a photo; any app's Share → ViTranslate does the same.
- **All text.** The list button shows everything as a scrollable list of original and translation, with copy, share and "read all aloud".
- **Save to history.** The bookmark button keeps the picture with its translations. History shows saved pictures above the conversations; open one to tap, play or list its text again, or delete it.
- **Sharp reading.** The text is read from a full-resolution photo of the view, not the screen's frame, so small print on timetables and menus is read properly.
- **Real names and board words.** Offline, station and place names and common board words (Taiwan Railway and MRT, for a start) come from a word list rather than their characters' meaning: 八堵 is Badu, not "Eight", and 區間 is Local, not "Interval". Bilingual signs show their own English.
- **Better translations online.** With online mode set up, each picture's text is also sent to your relay as one list and translated together by Gemini, so every piece has the rest as context. The offline translation shows at once and is replaced when the better one arrives. Turn it off in Settings → Chat → Camera.
- **Online, when you ask.** With online mode set up, the cloud button sends the held picture to your relay for Gemini to read and translate: better for menus, handwriting and stylised fonts, and the only way to read Arabic and Thai script. "Explain" on a tapped translation asks Gemini what a dish is or what a notice means. For food it lists the usual ingredients, marks likely allergens (peanuts, tree nuts, shellfish, fish, dairy, egg, gluten, soy, sesame) and says whether the dish is vegetarian or vegan, what meat or alcohol it has and how spicy it is. These describe the dish as it's usually made; anyone with an allergy should still check with the staff. Nothing is sent unless you tap.

Offline, ML Kit text recognition reads Latin, Chinese, Devanagari, Japanese and Korean script, and the offline ML Kit models translate. Each script's reader downloads once through Google Play services (a few MB), and a missing translation model downloads when first needed. Each piece is translated once and remembered, so looking at the same picture again costs nothing.

## Phrase cards

The keyboard button opens a page for typing instead of speaking. Translate a sentence, play it, or **Show** it full screen in large bold type, turned to face the other person, with the screen at full brightness and your own sentence small underneath. Save frequent sentences as cards; each language comes with a few suggestions.

## In-app updates

Release builds update themselves outside the Play Store:

1. Every push to `main` runs `.github/workflows/release.yml`. It tests the app, builds a release APK signed with the project's release key, and publishes a GitHub release with the APK and an `update.json` (version, URL, SHA-256).
2. The app reads `releases/latest/download/update.json` at launch and every 12 hours. With **Settings → App updates → automatically** on (the default), it downloads new versions on Wi-Fi, checks the SHA-256 and installs with PackageInstaller.
3. Android asks once to allow ViTranslate to install apps. Each install may also need a tap on the system prompt or the "ready to install" notification. On Android 12+, once ViTranslate has installed itself, later updates can go through without a prompt.

Debug builds don't check for updates: they are signed with a different key, which Android would refuse. To switch from a debug build to updating releases, uninstall it once and install the APK from the latest GitHub release.

The signing key and the CI secrets are described in [`signing/README.md`](signing/README.md). The key is not in git.

## Privacy

Audio is processed in memory and dropped; only the text transcript is stored, on the phone. Camera frames are read on the phone; a picture is saved only when you tap Save, and sent (to your relay) only when you tap the cloud or Explain button. Text is sent only when you tap Explain. Offline, the network is used only to download model packs and app updates. Online mode is opt-in per conversation, always shown by a banner, and goes only to the relay you deploy. There is no analytics.

## Building

Requirements: JDK 17 or newer, Android SDK with platform `android-37.2` (`compileSdk` 37.2, `minSdk` 26).

```sh
./gradlew :app:assembleDebug       # APK in app/build/outputs/apk/debug/
./gradlew :app:testDebugUnitTest   # JVM unit tests
```

The first build downloads the sherpa-onnx 2.0.4 AAR (~58 MB, Kotlin API and native libraries) from its GitHub release into `app/libs/`, which git ignores.

Toolchain: AGP 9.5 (built-in Kotlin), Kotlin 2.5, Gradle 9.9, Compose BOM 2026.12, Room with KSP.

## First run

1. The setup screen lists the packs for the chosen languages: VAD (2 MB), the English and Hindi recognisers, and ML Kit's Hindi model (~30 MB). Download them once, preferably on Wi-Fi. They download in the background and survive closing the app.
2. It also checks the phone's TTS voices. If the Hindi voice is missing, **Get voice** opens the system's voice installer. Captions work without it.
3. Lay the phone flat between you. Each person taps their own button and speaks.

Model files are fetched one by one from the sherpa-onnx Hugging Face repositories, which downloads only the int8 files the app uses. If that fails, the app falls back to the official GitHub release archive and keeps only the needed files. That archive is much larger (310 MB for the English pack).

## Status and what to check on your phone

* Verified here: the project builds and the unit tests pass. I also ran the same int8 model files and VAD settings through sherpa-onnx's desktop build on its test clips. Both recognisers transcribe correctly, and the turn closes 500 ms after speech ends.
* **Not yet run on a device.** This build environment has no emulator acceleration, so the app's UI, audio capture, ML Kit and TTS still need a first run on a real phone.
* The Hugging Face per-file URLs could not be reached from the build environment. The GitHub archive fallback URLs were checked.
* **Hindi recognition** now streams with Vosk small (real-time factor 0.09 on two desktop threads), so it should keep up on most phones. Words it doesn't know come out as nothing rather than guesses; a larger Vosk Hindi model (1.5 GB) or IndicConformer would do better still. A new recogniser is one entry in `ModelCatalog` plus a `Recognizer` implementation.
* **Phase 3 is untested against the live services.** The relay passes its tests with a mock provider, and the Gemini messages were checked against the official SDK's wire format, but no call has gone to Gemini Live Translate or Sarvam with a real key, and the app has not talked to a deployed relay. The Kokoro English voice was checked on a desktop (Whisper transcribed its output correctly) but not on a phone, where it may be slower than real time on mid tier devices.
* **The eight newer languages** (Japanese, Korean, Spanish, French, German, Italian, Arabic, Thai) were checked only partly: SenseVoice transcribed its Japanese and Korean test clips correctly here, but Whisper has not been tried on real speech in the other six, and their interface text and starter phrases were written without a native speaker's review. Arabic is shown right to left. Each person may need to install their language's voice in Android's text-to-speech settings.
* **Hands-free mode and the punctuation model have not run on a phone.** Language detection and punctuation were checked with the same models in sherpa-onnx's desktop build; the app's hands-free loop was checked only by unit tests.
* Speech that runs past the maximum length (15 s by default) is cut and translated as one line. Clause-by-clause translation of long speech is still to do.

## Next phases (from the plan)

* **Phase 2, Conversation**: auto turn-taking, earbuds and listen modes, Kannada and Tamil packs, echo and noise tuning. Taiwanese Hokkien could follow as a listen-only experiment.
