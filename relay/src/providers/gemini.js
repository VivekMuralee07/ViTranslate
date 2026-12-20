// Gemini Live Translate: speech in, translated speech and both transcripts out.
// Wire format follows google-genai 3.12 (LiveConnectConfig.translationConfig) and the
// google-gemini/cookbook Get_started_LiveTranslate quickstart.

import { GoogleGenAI, Modality } from '@google/genai';
import { createSettler } from './settle.js';

export const DEFAULT_GEMINI_MODEL = 'gemini-4-live-translate';

/** Pulls the parts the relay forwards out of one LiveServerMessage. Pure, for tests. */
export function mapGeminiMessage(msg) {
  const out = { source: null, translation: null, audio: [], complete: false, error: null };
  const content = msg?.serverContent;
  if (content) {
    if (content.inputTranscription?.text) out.source = content.inputTranscription.text;
    if (content.outputTranscription?.text) out.translation = content.outputTranscription.text;
    for (const part of content.modelTurn?.parts ?? []) {
      const data = part.inlineData?.data;
      if (data && (part.inlineData.mimeType ?? 'audio/pcm').startsWith('audio/')) {
        out.audio.push(Buffer.from(data, 'base64'));
      }
    }
    if (content.turnComplete || content.generationComplete) out.complete = true;
  }
  if (msg?.goAway) out.error = 'Session ended by the service';
  return out;
}

export function geminiProvider({ apiKey, model = DEFAULT_GEMINI_MODEL, ai = null }) {
  const client = ai ?? new GoogleGenAI({ apiKey, httpOptions: { apiVersion: 'v1beta' } });

  return {
    async open({ target, onSource, onTranslation, onAudio }) {
      const settler = createSettler();
      let closed = false;
      const session = await client.live.connect({
        model,
        config: {
          responseModalities: [Modality.AUDIO],
          translationConfig: { targetLanguageCode: target, echoTargetLanguage: false },
          inputAudioTranscription: {},
          outputAudioTranscription: {},
        },
        callbacks: {
          onmessage: (msg) => {
            const m = mapGeminiMessage(msg);
            if (m.source) onSource(m.source);
            if (m.translation) {
              settler.output();
              onTranslation(m.translation);
            }
            for (const pcm of m.audio) {
              settler.output();
              onAudio(pcm);
            }
            if (m.complete) settler.complete();
          },
          onerror: () => settler.cancel(),
          onclose: () => settler.cancel(),
        },
      });

      return {
        sendAudio(pcm) {
          if (closed) return;
          session.sendRealtimeInput({
            audio: { data: pcm.toString('base64'), mimeType: 'audio/pcm;rate=16000' },
          });
        },
        async end() {
          if (!closed) session.sendRealtimeInput({ audioStreamEnd: true });
          await settler.end();
        },
        close() {
          if (closed) return;
          closed = true;
          settler.cancel();
          try {
            session.close();
          } catch {
            // already closed
          }
        },
      };
    },
  };
}
