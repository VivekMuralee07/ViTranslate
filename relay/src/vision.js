// Photo translation and explanations through Gemini, for the camera page's online mode.
// The phone sends one picture (or one piece of text) only when its owner taps for it; the
// relay forwards it and keeps nothing.

import { GoogleGenAI } from '@google/genai';

export const DEFAULT_VISION_MODEL = 'gemini-flash-latest';

/** Texts per Gemini call when translating a picture's text. */
export const TEXTS_BATCH = 40;

/** Fast models for translating a picture's text, tried in order (missing ones are skipped). */
export const FAST_TEXT_MODELS = ['gemini-flash-lite-latest'];
/** Pauses before asking a busy model again. */
export const TEXT_BUSY_DELAYS_MS = [700, 1500];
export const TEXT_TIMEOUT_MS = 15000;
export const TEXT_LAST_TIMEOUT_MS = 25000;

const LANGUAGE_NAMES = {
  en: 'English', hi: 'Hindi', 'zh-TW': 'Traditional Chinese (Taiwan)', ja: 'Japanese', ko: 'Korean',
  es: 'Spanish', fr: 'French', de: 'German', it: 'Italian', ar: 'Arabic', th: 'Thai',
};

export function languageName(code) {
  return LANGUAGE_NAMES[code] ?? code;
}

const IMAGE_SCHEMA = {
  type: 'object',
  properties: {
    blocks: {
      type: 'array',
      items: {
        type: 'object',
        properties: {
          text: { type: 'string', description: 'The text exactly as written in the picture.' },
          translation: { type: 'string' },
          language: { type: 'string', description: 'BCP-47 code of the text, e.g. zh-TW, ja, ar, th, en.' },
          box: {
            type: 'array',
            items: { type: 'integer' },
            description: '[ymin, xmin, ymax, xmax] of the text, each 0-1000 relative to the picture.',
          },
        },
        required: ['text', 'translation', 'language', 'box'],
      },
    },
  },
  required: ['blocks'],
};

export function imagePrompt({ source, target }) {
  const from = source && source !== 'auto' ? `The text is mostly in ${languageName(source)}. ` : '';
  return (
    `Read every piece of text in this picture (signs, menus, labels, notices, handwriting). ${from}` +
    `Group text that belongs together (one menu item with its price, one sentence, one heading) into one block. ` +
    `Translate each block into ${languageName(target)} as a traveller would need it: natural, short, keeping ` +
    `numbers, prices and brand names. If a block is already in ${languageName(target)}, repeat it unchanged. ` +
    `Give each block's box as [ymin, xmin, ymax, xmax] from 0 to 1000.`
  );
}

export function explainPrompt({ text, source, target }) {
  const from = source && source !== 'auto' ? ` (${languageName(source)})` : '';
  return (
    `A traveller pointed their camera at this text${from}: "${text}".\n` +
    `In ${languageName(target)}, explain in at most four short sentences what it is. For a dish or drink: what is in it, ` +
    `how it tastes, and common allergens (nuts, shellfish, dairy, egg, gluten, soy, pork, beef, alcohol) if likely. ` +
    `For a sign or notice: what it asks or warns and what to do. Plain text, no markdown, no preamble.`
  );
}

const TEXTS_SCHEMA = {
  type: 'object',
  properties: { translations: { type: 'array', items: { type: 'string' } } },
  required: ['translations'],
};

/** The pieces of text read from one picture, translated together so each has the others as context. */
export function textsPrompt({ texts, source, target, context = null }) {
  const from = source && source !== 'auto' ? ` from ${languageName(source)}` : '';
  const list = texts.map((t, i) => `${i + 1}. ${JSON.stringify(t)}`).join('\n');
  const around = context?.length
    ? `Other text on the same photo, for context only (do not translate it): ${context.map((t) => JSON.stringify(t)).join(', ')}\n`
    : '';
  return (
    around +
    `These ${texts.length} pieces of text were read, in order, from one photo of a sign, menu, timetable, label or screen. ` +
    `Translate each one${from} into ${languageName(target)}, using the other pieces as context for what the place is.\n` +
    `- Keep numbers, times, dates, prices, train and platform numbers, and codes exactly.\n` +
    `- Use the official or commonly used romanised names for places and stations (for example 八堵 Badu, 猴硐 Houtong, 瑞芳 Ruifang, 菁桐 Jingtong), not the meaning of their characters.\n` +
    `- Use the usual terms for the context (for example 區間 on a Taiwan Railway board is "Local", 月台 "Platform", 開往 "Bound for").\n` +
    `- Keep short labels short; a table cell stays a few words. The reader may have misread a character; give the name it must have been.\n` +
    `- Keep marks such as ▲ △ ※ in front of the translation.\n` +
    `- If a piece already contains its ${languageName(target)} wording (a bilingual sign), give that wording, corrected if it was misread.\n` +
    `- If a piece is already entirely in ${languageName(target)}, return it unchanged.\n` +
    `Return JSON {"translations": [...]} with exactly ${texts.length} strings, in the same order.\n\n${list}`
  );
}

/** Keeps only well-formed blocks with a sane box. Pure, for tests. */
export function cleanBlocks(raw) {
  const blocks = Array.isArray(raw?.blocks) ? raw.blocks : [];
  return blocks
    .filter((b) => typeof b?.text === 'string' && b.text.trim() && typeof b.translation === 'string')
    .filter((b) => Array.isArray(b.box) && b.box.length === 4 && b.box.every((n) => Number.isFinite(n)))
    .map((b) => {
      const [y0, x0, y1, x1] = b.box.map((n) => Math.min(1000, Math.max(0, Math.round(n))));
      return {
        text: b.text.trim(),
        translation: b.translation.trim(),
        language: typeof b.language === 'string' ? b.language : '',
        box: [Math.min(y0, y1), Math.min(x0, x1), Math.max(y0, y1), Math.max(x0, x1)],
      };
    })
    .filter((b) => b.box[2] > b.box[0] && b.box[3] > b.box[1]);
}

/**
 * The newest stable Flash model that can generate content, from the service's own list; used when
 * the configured model is not found (Google retires names). Pure apart from the list, for tests.
 */
export function pickFlashModel(models) {
  const usable = models
    .filter((m) => typeof m?.name === 'string')
    .filter((m) => !Array.isArray(m.supportedActions) || m.supportedActions.includes('generateContent'))
    .map((m) => m.name.replace(/^models\//, ''))
    .filter((n) => /flash/.test(n) && !/(live|tts|image|audio|embedding|thinking|exp)/.test(n));
  const version = (n) => Number((n.match(/gemini-(\d+(?:\.\d+)?)/) ?? [])[1] ?? 0);
  const rank = (n) => (/(preview|lite)/.test(n) ? 0 : 1);
  usable.sort((a, b) => rank(b) - rank(a) || version(b) - version(a) || a.length - b.length);
  return usable[0] ?? null;
}

/**
 * Fast models for translating short texts, best first, from the service's own model list: Flash-Lite
 * models (newest first), then Flash models; stable before preview. Pure apart from the list, for tests.
 */
export function rankTextModels(models) {
  const names = models
    .filter((m) => typeof m?.name === 'string')
    .filter((m) => !Array.isArray(m.supportedActions) || m.supportedActions.includes('generateContent'))
    .map((m) => m.name.replace(/^models\//, ''))
    .filter((n) => /^gemini-.*flash/.test(n) && !/(live|tts|image|audio|embedding|thinking|exp|computer|native)/.test(n));
  const version = (n) => Number((n.match(/gemini-(\d+(?:\.\d+)?)/) ?? [])[1] ?? (/latest/.test(n) ? 99 : 0));
  const score = (n) => (/lite/.test(n) ? 0 : 2) + (/preview/.test(n) ? 1 : 0);
  return [...new Set(names)].sort((a, b) => score(a) - score(b) || version(b) - version(a) || a.length - b.length);
}

const isModelMissing = (err) => /not found|is not supported for generateContent|404/i.test(String(err?.message ?? err));

export function createVision({ apiKey, model = DEFAULT_VISION_MODEL, textModels = FAST_TEXT_MODELS, ai = null, log = () => {} }) {
  // v1beta, like the conversation provider: the "-latest" model names live there.
  const client = ai ?? new GoogleGenAI({ apiKey, httpOptions: { apiVersion: 'v1beta' } });
  let current = model;

  // Translating labels needs no long reasoning. Gemini 3 models take a thinking level, 2.5 models a
  // budget; whatever a model refuses is remembered per model, and the call is made again without it.
  const thinkingFor = new Map();
  const firstThinking = (name) => (/gemini-2\./.test(name) ? { thinkingBudget: 0 } : { thinkingLevel: 'MINIMAL' });
  const thinkingRefused = (err) => /thinking/i.test(String(err?.message ?? err)) && /invalid|not supported|unsupported|400/i.test(String(err?.message ?? err));

  async function call(params, name, timeoutMs = 0) {
    const thinking = thinkingFor.has(name) ? thinkingFor.get(name) : firstThinking(name);
    const config = { ...(params.config ?? {}) };
    if (thinking) config.thinkingConfig = thinking;
    let timer;
    if (timeoutMs) {
      const controller = new AbortController();
      timer = setTimeout(() => controller.abort(), timeoutMs);
      config.abortSignal = controller.signal;
    }
    try {
      return await client.models.generateContent({ ...params, config, model: name });
    } catch (err) {
      if (config.abortSignal?.aborted) throw Object.assign(new Error(`${name} took longer than ${timeoutMs} ms`), { timedOut: true });
      if (!thinking || !thinkingRefused(err)) throw err;
      thinkingFor.set(name, thinking.thinkingLevel ? { thinkingBudget: 0 } : null);
      return call(params, name, timeoutMs);
    } finally {
      clearTimeout(timer);
    }
  }

  /** generateContent with the current model; if that model is gone, switches to an available Flash model once. */
  async function generate(params) {
    try {
      return await call(params, current);
    } catch (err) {
      if (!isModelMissing(err)) throw err;
      const listed = [];
      const pager = await client.models.list();
      for await (const m of pager) listed.push(m);
      const next = pickFlashModel(listed);
      if (!next || next === current) throw err;
      current = next;
      return call(params, current);
    }
  }

  // Text translation must answer while the person is still looking at the picture. The candidates
  // come from the service's model list (names are retired often): Flash-Lite first, then Flash. A
  // busy model (503/429) is asked again after a moment; a missing one is dropped; a slow one is passed
  // over. The one that answered is tried first next time. The main model is the last resort.
  let textOrder = null;
  let listedAt = 0;
  const skip = new Set();
  const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
  const isBusy = (err) => /429|500|502|503|504|overloaded|unavailable|high demand|RESOURCE_EXHAUSTED/i.test(String(err?.message ?? err));

  async function textCandidates() {
    if (!textOrder || Date.now() - listedAt > 6 * 3600_000) {
      let ranked = [];
      try {
        const listed = [];
        const pager = await client.models.list();
        for await (const m of pager) listed.push(m);
        ranked = rankTextModels(listed).slice(0, 4);
      } catch (err) {
        log('warn', 'listing models failed', { error: String(err?.message ?? err).slice(0, 160) });
      }
      const keep = textOrder?.[0] && !skip.has(textOrder[0]) ? [textOrder[0]] : [];
      textOrder = [...new Set([...keep, ...textModels, ...ranked].filter((n) => n !== model)), model];
      listedAt = Date.now();
      log('info', 'texts models', { order: textOrder });
    }
    return textOrder.filter((n) => !skip.has(n));
  }

  async function generateText(params) {
    let lastErr;
    for (const name of await textCandidates()) {
      const last = name === model;
      for (let attempt = 0; attempt < (last ? 1 : 3); attempt++) {
        const started = Date.now();
        try {
          const response = await call(params, name, last ? TEXT_LAST_TIMEOUT_MS : TEXT_TIMEOUT_MS);
          log('info', 'texts model', { model: name, ms: Date.now() - started, attempt });
          textOrder = [name, ...textOrder.filter((n) => n !== name)];
          return response;
        } catch (err) {
          lastErr = err;
          log('warn', 'texts model failed', { model: name, ms: Date.now() - started, attempt, error: String(err?.message ?? err).slice(0, 160) });
          if (isModelMissing(err)) {
            skip.add(name);
            break;
          }
          if (err?.timedOut) break;
          if (!isBusy(err)) throw err;
          await wait(TEXT_BUSY_DELAYS_MS[attempt] ?? 1500);
        }
      }
    }
    throw lastErr ?? new Error('No model answered');
  }

  return {
    async readImage({ image, mimeType = 'image/jpeg', source, target }) {
      const response = await generate({
        contents: [
          {
            role: 'user',
            parts: [{ inlineData: { mimeType, data: image } }, { text: imagePrompt({ source, target }) }],
          },
        ],
        config: { responseMimeType: 'application/json', responseJsonSchema: IMAGE_SCHEMA, temperature: 0.2 },
      });
      let parsed;
      try {
        parsed = JSON.parse(response.text ?? '');
      } catch {
        throw new Error('The service sent an unreadable answer');
      }
      return { blocks: cleanBlocks(parsed) };
    },

    async translateTexts({ texts, source, target }) {
      // A timetable has well over a hundred cells: answered in batches at the same time, it comes
      // back in seconds. Each batch carries the whole board's labels as context.
      if (texts.length > TEXTS_BATCH) {
        const context = [...new Set(texts)].filter((t) => !/^[\d\s:：.\-]+$/.test(t)).slice(0, 120);
        const batches = [];
        for (let i = 0; i < texts.length; i += TEXTS_BATCH) batches.push(texts.slice(i, i + TEXTS_BATCH));
        const parts = await Promise.allSettled(batches.map((batch) => translateBatch({ texts: batch, source, target, context })));
        if (parts.every((p) => p.status === 'rejected')) throw parts[0].reason;
        // A batch that failed comes back as nulls: the app keeps its own translation for those.
        const translations = parts.flatMap((p, i) => (p.status === 'fulfilled' ? p.value.translations : batches[i].map(() => null)));
        const missing = translations.filter((t) => t === null).length;
        return missing ? { translations, missing } : { translations };
      }
      return translateBatch({ texts, source, target });
    },

    async explain({ text, source, target }) {
      const response = await generate({
        contents: [{ role: 'user', parts: [{ text: explainPrompt({ text, source, target }) }] }],
        config: { temperature: 0.3 },
      });
      const explanation = (response.text ?? '').trim();
      if (!explanation) throw new Error('No explanation came back');
      return { explanation };
    },
  };

  async function translateBatch({ texts, source, target, context = null }) {
      const response = await generateText({
        contents: [{ role: 'user', parts: [{ text: textsPrompt({ texts, source, target, context }) }] }],
        config: { responseMimeType: 'application/json', responseJsonSchema: TEXTS_SCHEMA, temperature: 0.1 },
      });
      let parsed;
      try {
        parsed = JSON.parse(response.text ?? '');
      } catch {
        throw new Error('The service sent an unreadable answer');
      }
      const out = Array.isArray(parsed?.translations) ? parsed.translations : [];
      if (out.length !== texts.length) throw new Error(`Expected ${texts.length} translations, got ${out.length}`);
      return { translations: out.map((t, i) => (typeof t === 'string' && t.trim() ? t.trim() : texts[i])) };
  }
}
