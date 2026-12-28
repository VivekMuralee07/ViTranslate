# ViTranslate relay

A small Node service for the app's **online mode**. The phone streams one turn of speech here
over a WebSocket; the relay forwards it to a translation service and streams the results back.
The relay exists so API keys never ship inside the app.

- **Gemini Live Translate** (`gemini-4-live-translate`): speech in, translated speech plus both
  transcripts out. Used for every language pair.
- **Sarvam Saaras v4** (optional): Indian speech, including mixed Hindi-English, to English text.
  The phone speaks the English with its own voice.

Nothing is stored. Audio and text pass through memory only, and logs hold timings and errors,
never transcripts.

## Deploy on Render

1. In Render, choose **New → Blueprint** and pick this repository. It reads `render.yaml`.
2. Enter `GEMINI_API_KEY` (from Google AI Studio) and, optionally, `SARVAM_API_KEY`.
3. After the deploy, open the service's **Environment** tab and copy `RELAY_TOKEN`.
4. In the app: **Settings → Online mode**, enter the relay address
   (`wss://<your-service>.onrender.com`) and the token.

The free plan sleeps when idle and takes about a minute to wake. While it wakes, the app
translates that turn offline instead.

## Run locally

```bash
cd relay
npm ci
RELAY_TOKEN=$(openssl rand -hex 16) GEMINI_API_KEY=... npm start   # port 8080
RELAY_TOKEN=local-test-token-123 RELAY_MOCK=1 npm start            # no keys: fake translations
npm test
```

| Variable | |
|---|---|
| `RELAY_TOKEN` | Required. Shared secret the app sends as `Authorization: Bearer …`, 16+ characters |
| `GEMINI_API_KEY` | Enables the `gemini` provider |
| `GEMINI_MODEL` | Optional override, default `gemini-4-live-translate` |
| `SARVAM_API_KEY` | Enables the `sarvam` provider |
| `RELAY_MOCK=1` | Adds a `mock` provider for testing without keys |
| `PORT` | Default 8080 |

## Protocol (v1)

WebSocket at `/v1/translate`, one turn at a time per connection.

| Direction | Message |
|---|---|
| relay → phone | `{"type":"ready","providers":["gemini","sarvam"]}` on connect |
| phone → relay | `{"type":"start","source":"hi","target":"en","provider":"gemini"}` |
| phone → relay | binary: 16-bit little-endian PCM, 16 kHz mono |
| phone → relay | `{"type":"end"}` when the speaker stops, or `{"type":"cancel"}` |
| relay → phone | `{"type":"source","text":"…"}` and `{"type":"translation","text":"…"}`, appended in order |
| relay → phone | binary: translated speech, 16-bit PCM, 24 kHz mono (Gemini only) |
| relay → phone | `{"type":"done"}` or `{"type":"error","message":"…"}` |

### Camera page (HTTP)

Both need `Authorization: Bearer <RELAY_TOKEN>` and `GEMINI_API_KEY` on the relay (503 without it).
The model is `gemini-flash-latest` unless `GEMINI_VISION_MODEL` says otherwise.

| Request | Answer |
|---|---|
| `POST /v1/image` `{"image":"<base64 JPEG>","mimeType":"image/jpeg","source":"zh-TW" or "auto","target":"en"}` | `{"blocks":[{"text":"出口","translation":"Exit","language":"zh-TW","box":[ymin,xmin,ymax,xmax]}]}`, boxes 0–1000 across the picture |
| `POST /v1/texts` `{"texts":["開往八堵","區間"],"source":"zh-TW" or "auto","target":"en"}` (up to 200) | `{"translations":["Bound for Badu","Local"]}`, same order, each translated with the others as context |
| `POST /v1/explain` `{"text":"滷肉飯","source":"zh-TW","target":"en"}` | `{"explanation":"…","kind":"dish","summary":"…","ingredients":[…],"allergens":["soy"],"contains":["pork"],"vegetarian":"no","vegan":"no","spice":"none"}`. `explanation` repeats `summary` for older apps; the food fields are empty or `"unknown"` for signs |
| `POST /v1/meaning` `{"text":"Water please","translation":"給我水","source":"en","target":"zh-TW"}` | `{"literal":"Give me water.","tone":"casual","toneNote":"…","notes":["…"],"alternatives":[{"text":"請給我一杯水。","label":"more polite","meaning":"…"}]}`, explained in the source language |

Errors are `{"error":"…"}` with 400, 401, 413 (over 8 MB), 502 or 503. Pictures and text are
forwarded and dropped; logs carry timings only.

The Gemini message shapes were checked against the `@google/genai` 3.12 SDK and Google's
Live Translate quickstart. The Sarvam ones follow the `sarvamai` 1.1.23 SDK. Neither has been
run against the live services yet: that needs real keys.
