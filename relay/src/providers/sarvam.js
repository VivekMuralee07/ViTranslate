// Sarvam Saaras v4 for code-mixed Indian speech ("Hinglish"). It returns text only:
// one socket transcribes in code-mix form (English words stay English) for the caption,
// a second translates to English. The phone speaks the English with its own voice.
// Wire format follows the sarvamai 1.1.23 SDK (speechToTextStreaming).

import { SarvamAIClient } from 'sarvamai';
import { createSettler } from './settle.js';

/** Indian languages Saaras accepts, keyed by the app's language codes. */
export const SARVAM_LANGUAGES = {
  hi: 'hi-IN', kn: 'kn-IN', ta: 'ta-IN', te: 'te-IN', bn: 'bn-IN',
  mr: 'mr-IN', gu: 'gu-IN', ml: 'ml-IN', pa: 'pa-IN',
};

/** The transcript in one socket message, or null. Pure, for tests. */
export function sarvamTranscript(message) {
  if (message?.type !== 'data') return null;
  const text = message.data?.transcript;
  return typeof text === 'string' && text.trim() ? text.trim() : null;
}

export function sarvamProvider({ apiKey, client = null }) {
  const sarvam = client ?? new SarvamAIClient({ apiSubscriptionKey: apiKey });

  async function connect(languageCode, mode, onText, settler) {
    const socket = await sarvam.speechToTextStreaming.connect({
      'language-code': languageCode,
      model: 'saaras:v4',
      mode,
      input_audio_codec: 'pcm_s16le',
      sample_rate: '16000',
      flush_signal: 'true',
    });
    socket.on('message', (message) => {
      const text = sarvamTranscript(message);
      if (text) {
        settler.output();
        onText(text);
      }
    });
    socket.on('error', () => settler.cancel());
    await socket.waitForOpen();
    return socket;
  }

  return {
    async open({ source, target, onSource, onTranslation }) {
      const languageCode = SARVAM_LANGUAGES[source];
      if (!languageCode) throw new Error(`Sarvam does not take "${source}"`);
      if (!target.startsWith('en')) throw new Error('Sarvam translates to English only');

      // Transcripts arrive per voice segment; separate them with a space for the phone to append.
      const spaced = (emit) => {
        let first = true;
        return (text) => {
          emit(first ? text : ` ${text}`);
          first = false;
        };
      };
      const sourceSettler = createSettler({ quietMs: 900, firstOutputMs: 5_000 });
      const translationSettler = createSettler({ quietMs: 900, firstOutputMs: 5_000 });
      const [codemix, translate] = await Promise.all([
        connect(languageCode, 'codemix', spaced(onSource), sourceSettler),
        connect(languageCode, 'translate', spaced(onTranslation), translationSettler),
      ]);
      const sockets = [codemix, translate];
      let closed = false;

      return {
        sendAudio(pcm) {
          if (closed) return;
          const audio = pcm.toString('base64');
          for (const s of sockets) s.transcribe({ audio, sample_rate: 16000, encoding: 'audio/wav' });
        },
        async end() {
          if (!closed) for (const s of sockets) s.flush();
          await Promise.all([sourceSettler.end(), translationSettler.end()]);
        },
        close() {
          if (closed) return;
          closed = true;
          sourceSettler.cancel();
          translationSettler.cancel();
          for (const s of sockets) {
            try {
              s.close();
            } catch {
              // already closed
            }
          }
        },
      };
    },
  };
}
