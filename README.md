# ViTranslate

Live conversation translator for Android. Two people who share no language talk normally and each reads and hears the other in their own language, **fully offline by default**.

It follows the build plan *Live conversation translator: build plan*. This repository is at **Phase 1 (MVP)**:

| Phase 1 item in the plan | Where it is |
|---|---|
| Push-to-talk buttons, one per side | `ui/conversation/ConversationScreen.kt`, `pipeline/ConversationEngine.kt` |
| English and Hindi | `core/Language.kt`, `models/ModelCatalog.kt` |
| Split-screen captions, top half turned 180°, "translating" notice facing the other person | `ui/conversation/ConversationScreen.kt` |
| ML Kit translation, system voices | `translate/TextTranslator.kt`, `tts/Speaker.kt` |
| Transcript saved, replay per line, export to text | `data/`, `ui/history/` |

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
  * English: streaming Zipformer (int8, ~72 MB). Words appear as they are spoken.
  * Hindi: Whisper base, multilingual (int8, ~160 MB), with the language locked to Hindi. Partials are refreshed every 1.5 s, greyed out.
  * Whisper tiny and small are also offered for either language.
* **Hearing itself**: the mic is closed while the phone speaks. Tapping a talk button while it speaks cuts the voice off and starts listening.
* **Latency**: each of your own lines shows *text / translated / voice* times, measured from the moment you stopped speaking. These are the numbers to check against the plan's targets: captions within 0.5 s, voice within 1.5 s, 2.5 s at worst. They are also logged under the `ConversationEngine` tag.

## Privacy

Audio is processed in memory and dropped; only the text transcript is stored, on the phone. The network is used only to download model packs. There is no analytics.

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
* **Expect Hindi latency to be the weak point.** Whisper base took 0.9 s to decode a 7 s clip on a desktop CPU, so a phone will likely miss the 1.5 s voice target for long Hindi sentences. Whisper tiny is faster but less accurate. This is exactly the plan's Phase 0 question: measure on your own voice, then try IndicConformer. A new recogniser is one entry in `ModelCatalog` plus a `Recognizer` implementation.
* Speech that runs past the maximum length (15 s by default) is cut and translated as one line. Clause-by-clause translation of long speech is still to do.

## Next phases (from the plan)

* **Phase 2, Conversation**: auto turn-taking, earbuds and listen modes, Mandarin, Kannada and Tamil packs, echo and noise tuning.
* **Phase 3, Polish and online**: online mode through a small Node relay on Render to Gemini Live Translate, behind one provider interface; code-mix fallback; Kokoro voices; phrase cards; models by phone tier.
