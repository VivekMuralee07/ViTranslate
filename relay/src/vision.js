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
    `Say what it is. kind: "dish" for food, "drink" for a drink, "sign" for a sign or notice, otherwise "other". ` +
    `summary: in ${languageName(target)}, at most three short sentences. For a dish or drink: what it is and how it tastes. ` +
    `For a sign or notice: what it asks or warns and what to do. Plain text, no markdown.\n` +
    `For a dish or drink only (otherwise leave the lists empty and the flags "unknown"): ` +
    `ingredients: up to six main ingredients, in ${languageName(target)}, as usually made; ` +
    `allergens: those usually present, from this list only: ${ALLERGENS.join(', ')}; ` +
    `contains: from this list only: ${CONTAINS.join(', ')}; ` +
    `vegetarian and vegan: "yes", "no" or "unknown" as usually made; spice: "none", "mild", "hot" or "unknown".`
  );
}

export const ALLERGENS = ['peanuts', 'tree nuts', 'shellfish', 'fish', 'dairy', 'egg', 'gluten', 'soy', 'sesame'];
export const CONTAINS = ['pork', 'beef', 'chicken', 'seafood', 'alcohol'];
const FLAG = { type: 'string', enum: ['yes', 'no', 'unknown'] };

const EXPLAIN_SCHEMA = {
  type: 'object',
  properties: {
    kind: { type: 'string', enum: ['dish', 'drink', 'sign', 'other'] },
    summary: { type: 'string' },
    ingredients: { type: 'array', items: { type: 'string' } },
    allergens: { type: 'array', items: { type: 'string', enum: ALLERGENS } },
    contains: { type: 'array', items: { type: 'string', enum: CONTAINS } },
    vegetarian: FLAG,
    vegan: FLAG,
    spice: { type: 'string', enum: ['none', 'mild', 'hot', 'unknown'] },
  },
  required: ['kind', 'summary'],
};

/** Keeps only what the app can show: known words in the lists, short strings, sane defaults. */
export function cleanExplanation(parsed) {
  const str = (v, max) => (typeof v === 'string' ? v.trim().slice(0, max) : '');
  const pick = (v, allowed) => [...new Set((Array.isArray(v) ? v : []).filter((x) => allowed.includes(x)))];
  const flag = (v, allowed = ['yes', 'no', 'unknown']) => (allowed.includes(v) ? v : 'unknown');
  const kind = ['dish', 'drink', 'sign', 'other'].includes(parsed?.kind) ? parsed.kind : 'other';
  const food = kind === 'dish' || kind === 'drink';
  return {
    kind,
    summary: str(parsed?.summary, 600),
    ingredients: food ? (Array.isArray(parsed?.ingredients) ? parsed.ingredients : []).map((x) => str(x, 40)).filter(Boolean).slice(0, 6) : [],
    allergens: food ? pick(parsed?.allergens, ALLERGENS) : [],
    contains: food ? pick(parsed?.contains, CONTAINS) : [],
    vegetarian: food ? flag(parsed?.vegetarian) : 'unknown',
    vegan: food ? flag(parsed?.vegan) : 'unknown',
    spice: food ? flag(parsed?.spice, ['none', 'mild', 'hot', 'unknown']) : 'unknown',
  };
}

/** What a translation really says, for the person who typed the original. */
export function meaningPrompt({ text, translation, source, target }) {
  const src = languageName(source);
  const dst = languageName(target);
  return (
    `Someone who speaks ${src} wrote: "${text}"\n` +
    `It was translated into ${dst} as: "${translation}"\n` +
    `Help them understand what they are about to say. Write every explanation in ${src}.\n` +
    `literal: a word-for-word translation of the ${dst} text back into ${src}, so they see exactly what it says.\n` +
    `tone: how it comes across to a ${dst} speaker: "formal", "polite", "neutral", "casual" or "rude".\n` +
    `toneNote: one short sentence in ${src} about the tone or any problem (wrong meaning, too blunt, odd wording); empty if none.\n` +
    `notes: up to two short cultural or usage tips in ${src} for saying this in a ${dst}-speaking place; empty if none.\n` +
    `alternatives: up to three other ways to say it in ${dst}, each with label ("more polite", "more casual" or "more natural") ` +
    `and meaning (its sense in ${src}). Skip any that would be the same as the translation.`
  );
}

const MEANING_SCHEMA = {
  type: 'object',
  properties: {
    literal: { type: 'string' },
    tone: { type: 'string', enum: ['formal', 'polite', 'neutral', 'casual', 'rude'] },
    toneNote: { type: 'string' },
    notes: { type: 'array', items: { type: 'string' } },
    alternatives: {
      type: 'array',
      items: {
        type: 'object',
        properties: {
          text: { type: 'string' },
          label: { type: 'string', enum: ['more polite', 'more casual', 'more natural'] },
          meaning: { type: 'string' },
        },
        required: ['text', 'label', 'meaning'],
      },
    },
  },
  required: ['literal', 'tone'],
};

export function cleanMeaning(parsed, translation = '') {
  const str = (v, max) => (typeof v === 'string' ? v.trim().slice(0, max) : '');
  const same = (a) => a.replace(/[\s.。!！?？,，]/g, '') === translation.replace(/[\s.。!！?？,，]/g, '');
  return {
    literal: str(parsed?.literal, 600),
    tone: ['formal', 'polite', 'neutral', 'casual', 'rude'].includes(parsed?.tone) ? parsed.tone : 'neutral',
    toneNote: str(parsed?.toneNote, 300),
    notes: (Array.isArray(parsed?.notes) ? parsed.notes : []).map((n) => str(n, 300)).filter(Boolean).slice(0, 2),
    alternatives: (Array.isArray(parsed?.alternatives) ? parsed.alternatives : [])
      .map((a) => ({
        text: str(a?.text, 400),
        label: ['more polite', 'more casual', 'more natural'].includes(a?.label) ? a.label : 'more natural',
        meaning: str(a?.meaning, 400),
      }))
      .filter((a) => a.text && !same(a.text))
      .slice(0, 3),
  };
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

    // Explanations are read while the person waits, so they use the fast models too.
    async explain({ text, source, target }) {
      const response = await generateText({
        contents: [{ role: 'user', parts: [{ text: explainPrompt({ text, source, target }) }] }],
        config: { responseMimeType: 'application/json', responseJsonSchema: EXPLAIN_SCHEMA, temperature: 0.3 },
      });
      const result = cleanExplanation(parseJson(response));
      if (!result.summary) throw new Error('No explanation came back');
      // `explanation` is what app versions before the structured answer read.
      return { explanation: result.summary, ...result };
    },

    async meaning({ text, translation, source, target }) {
      const response = await generateText({
        contents: [{ role: 'user', parts: [{ text: meaningPrompt({ text, translation, source, target }) }] }],
        config: { responseMimeType: 'application/json', responseJsonSchema: MEANING_SCHEMA, temperature: 0.3 },
      });
      const result = cleanMeaning(parseJson(response), translation);
      if (!result.literal) throw new Error('No explanation came back');
      return result;
    },
  };

  function parseJson(response) {
    try {
      return JSON.parse(response.text ?? '');
    } catch {
      throw new Error('The service sent an unreadable answer');
    }
  }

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
