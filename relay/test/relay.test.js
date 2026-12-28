import { test } from 'node:test';
import assert from 'node:assert/strict';
import WebSocket from 'ws';
import { createRelay } from '../src/server.js';
import { mockProvider } from '../src/providers/mock.js';
import { geminiProvider, mapGeminiMessage } from '../src/providers/gemini.js';
import { sarvamProvider, sarvamTranscript } from '../src/providers/sarvam.js';

const TOKEN = 'test-token-0123456789';
const quiet = () => {};

async function withRelay(providers, fn) {
  const relay = createRelay({ token: TOKEN, providers, log: quiet });
  const port = await relay.listen(0);
  try {
    await fn(`ws://127.0.0.1:${port}/v1/translate`, port);
  } finally {
    await relay.close();
  }
}

/** Connects and collects every message until the socket closes or `until` matches. */
function connect(url, token = TOKEN) {
  const ws = new WebSocket(url, { headers: { authorization: `Bearer ${token}` } });
  const events = [];
  const waiters = [];
  ws.on('message', (data, isBinary) => {
    events.push(isBinary ? { type: 'audio', bytes: data.length } : JSON.parse(data.toString()));
    for (const w of [...waiters]) w();
  });
  const waitFor = (type) =>
    new Promise((resolve, reject) => {
      const timer = setTimeout(() => reject(new Error(`timed out waiting for ${type}`)), 5000);
      const check = () => {
        const hit = events.find((e) => e.type === type);
        if (hit) {
          clearTimeout(timer);
          waiters.splice(waiters.indexOf(check), 1);
          resolve(hit);
        }
      };
      waiters.push(check);
      check();
    });
  return { ws, events, waitFor };
}

test('rejects a connection without the right token', async () => {
  await withRelay({ mock: mockProvider() }, async (url) => {
    const code = await new Promise((resolve) => {
      const ws = new WebSocket(url, { headers: { authorization: 'Bearer wrong' } });
      ws.on('unexpected-response', (_req, res) => resolve(res.statusCode));
      ws.on('error', () => {});
    });
    assert.equal(code, 401);
  });
});

test('health check lists providers without needing the token', async () => {
  await withRelay({ mock: mockProvider() }, async (_url, port) => {
    const res = await fetch(`http://127.0.0.1:${port}/healthz`);
    assert.deepEqual(await res.json(), { ok: true, protocol: 1, providers: ['mock'], vision: false });
  });
});

test('runs a turn end to end, buffering audio sent before the provider is ready', async () => {
  await withRelay({ mock: mockProvider() }, async (url) => {
    const c = connect(url);
    await c.waitFor('ready');
    c.ws.send(JSON.stringify({ type: 'start', source: 'hi', target: 'en', provider: 'mock' }));
    c.ws.send(Buffer.alloc(32000)); // one second of 16 kHz PCM
    c.ws.send(JSON.stringify({ type: 'end' }));
    await c.waitFor('done');
    const types = c.events.map((e) => e.type);
    assert.deepEqual(types, ['ready', 'source', 'translation', 'audio', 'done']);
    assert.equal(c.events[1].text, '[hi] 1.0 s of speech');
    assert.equal(c.events[2].text, '[en] translation of 1.0 s of speech');
    c.ws.close();
  });
});

test('reports an unknown provider as an error', async () => {
  await withRelay({ mock: mockProvider() }, async (url) => {
    const c = connect(url);
    await c.waitFor('ready');
    c.ws.send(JSON.stringify({ type: 'start', source: 'hi', target: 'en', provider: 'nope' }));
    const err = await c.waitFor('error');
    assert.match(err.message, /not configured/);
    c.ws.close();
  });
});

test('maps Gemini Live messages to transcripts, audio and completion', () => {
  const audio = Buffer.from([1, 2, 3, 4]);
  const m = mapGeminiMessage({
    serverContent: {
      inputTranscription: { text: 'नमस्ते', languageCode: 'hi' },
      outputTranscription: { text: 'Hello' },
      modelTurn: { parts: [{ inlineData: { mimeType: 'audio/pcm;rate=24000', data: audio.toString('base64') } }] },
      turnComplete: true,
    },
  });
  assert.equal(m.source, 'नमस्ते');
  assert.equal(m.translation, 'Hello');
  assert.deepEqual(m.audio, [audio]);
  assert.equal(m.complete, true);
  assert.deepEqual(mapGeminiMessage({ setupComplete: {} }).audio, []);
});

test('Gemini provider sends translation setup and audio in the Live API shape', async () => {
  const sent = [];
  let connectArgs;
  const fakeAi = {
    live: {
      async connect(args) {
        connectArgs = args;
        return {
          sendRealtimeInput(input) {
            sent.push(input);
            if (input.audioStreamEnd) {
              setTimeout(() => {
                args.callbacks.onmessage({ serverContent: { outputTranscription: { text: 'Go straight.' } } });
                args.callbacks.onmessage({ serverContent: { turnComplete: true } });
              }, 10);
            }
          },
          close() {},
        };
      },
    },
  };
  const got = [];
  const upstream = await geminiProvider({ ai: fakeAi }).open({
    source: 'hi', target: 'en',
    onSource: (t) => got.push(['source', t]),
    onTranslation: (t) => got.push(['translation', t]),
    onAudio: () => got.push(['audio']),
  });
  upstream.sendAudio(Buffer.from([0, 1]));
  await upstream.end();
  upstream.close();

  assert.equal(connectArgs.model, 'gemini-4-live-translate');
  assert.deepEqual(connectArgs.config.translationConfig, { targetLanguageCode: 'en', echoTargetLanguage: false });
  assert.deepEqual(connectArgs.config.inputAudioTranscription, {});
  assert.deepEqual(sent[0], { audio: { data: 'AAE=', mimeType: 'audio/pcm;rate=16000' } });
  assert.deepEqual(sent[1], { audioStreamEnd: true });
  assert.deepEqual(got, [['translation', 'Go straight.']]);
});

test('Sarvam provider opens code-mix and translate sockets and joins segments', async () => {
  const sockets = [];
  const fakeClient = {
    speechToTextStreaming: {
      async connect(args) {
        const handlers = {};
        const s = {
          args, sent: [],
          on: (event, fn) => (handlers[event] = fn),
          waitForOpen: async () => {},
          transcribe: (msg) => s.sent.push(msg),
          flush() {
            const texts = args.mode === 'codemix' ? ['मेरा phone', 'number है'] : ['My phone', 'number is'];
            texts.forEach((t, i) =>
              setTimeout(() => handlers.message({ type: 'data', data: { transcript: t } }), 5 * (i + 1)));
          },
          close() {},
        };
        sockets.push(s);
        return s;
      },
    },
  };
  let source = '';
  let translation = '';
  const upstream = await sarvamProvider({ client: fakeClient }).open({
    source: 'hi', target: 'en',
    onSource: (t) => (source += t),
    onTranslation: (t) => (translation += t),
  });
  upstream.sendAudio(Buffer.from([0, 1]));
  await upstream.end();
  upstream.close();

  assert.deepEqual(sockets.map((s) => s.args.mode).sort(), ['codemix', 'translate']);
  assert.equal(sockets[0].args['language-code'], 'hi-IN');
  assert.equal(sockets[0].args.model, 'saaras:v4');
  assert.deepEqual(sockets[0].sent[0], { audio: 'AAE=', sample_rate: 16000, encoding: 'audio/wav' });
  assert.equal(source, 'मेरा phone number है');
  assert.equal(translation, 'My phone number is');
  assert.equal(sarvamTranscript({ type: 'events', data: {} }), null);
});

test('Sarvam provider refuses languages and directions it cannot do', async () => {
  const p = sarvamProvider({ client: { speechToTextStreaming: {} } });
  await assert.rejects(p.open({ source: 'zh-TW', target: 'en' }), /does not take/);
  await assert.rejects(p.open({ source: 'hi', target: 'zh-TW' }), /English only/);
});

// --- Camera page: photo translation and explanations ---
import { createVision, cleanBlocks, imagePrompt } from '../src/vision.js';

function fakeAi(answer) {
  const calls = [];
  return {
    calls,
    models: {
      async generateContent(params) {
        calls.push(params);
        if (answer instanceof Error) throw answer;
        return { text: typeof answer === 'string' ? answer : JSON.stringify(answer) };
      },
    },
  };
}

async function post(port, path, body, token = TOKEN) {
  const res = await fetch(`http://127.0.0.1:${port}${path}`, {
    method: 'POST',
    headers: { authorization: `Bearer ${token}`, 'content-type': 'application/json' },
    body: JSON.stringify(body),
  });
  return { status: res.status, body: await res.json() };
}

async function withVisionRelay(ai, fn) {
  const relay = createRelay({ token: TOKEN, providers: {}, vision: createVision({ ai }), log: quiet });
  const port = await relay.listen(0);
  try {
    await fn(port);
  } finally {
    await relay.close();
  }
}

test('reads a photo: sends the picture and prompt, returns cleaned blocks', async () => {
  const ai = fakeAi({
    blocks: [
      { text: '出口', translation: 'Exit', language: 'zh-TW', box: [600, 400, 650, 300] },
      { text: '', translation: 'x', language: 'en', box: [0, 0, 1, 1] },
      { text: 'bad box', translation: 'x', language: 'en', box: [1, 2] },
    ],
  });
  await withVisionRelay(ai, async (port) => {
    const r = await post(port, '/v1/image', { image: 'AAAA', target: 'en', source: 'auto' });
    assert.equal(r.status, 200);
    assert.deepEqual(r.body.blocks, [{ text: '出口', translation: 'Exit', language: 'zh-TW', box: [600, 300, 650, 400] }]);
    const parts = ai.calls[0].contents[0].parts;
    assert.equal(parts[0].inlineData.data, 'AAAA');
    assert.match(parts[1].text, /into English/);
    assert.equal(ai.calls[0].config.responseMimeType, 'application/json');
  });
});

test('explains a dish with ingredients, allergens and diet flags', async () => {
  const ai = fakeAi({
    kind: 'dish',
    summary: 'Braised pork over rice.',
    ingredients: ['pork belly', 'soy sauce', 'rice'],
    allergens: ['soy', 'gluten', 'made up'],
    contains: ['pork', 'pork'],
    vegetarian: 'no',
    vegan: 'no',
    spice: 'none',
  });
  await withVisionRelay(ai, async (port) => {
    const r = await post(port, '/v1/explain', { text: '滷肉飯', source: 'zh-TW', target: 'en' });
    assert.equal(r.status, 200);
    // Older apps read `explanation`.
    assert.equal(r.body.explanation, 'Braised pork over rice.');
    assert.equal(r.body.kind, 'dish');
    assert.deepEqual(r.body.ingredients, ['pork belly', 'soy sauce', 'rice']);
    assert.deepEqual(r.body.allergens, ['soy', 'gluten']);
    assert.deepEqual(r.body.contains, ['pork']);
    assert.equal(r.body.vegetarian, 'no');
    assert.match(ai.calls[0].contents[0].parts[0].text, /滷肉飯/);
    assert.equal(ai.calls[0].config.responseMimeType, 'application/json');
  });
});

test('a sign gets no food details', async () => {
  const { cleanExplanation } = await import('../src/vision.js');
  const r = cleanExplanation({ kind: 'sign', summary: 'Exit this way.', allergens: ['soy'], vegetarian: 'yes' });
  assert.deepEqual(r.allergens, []);
  assert.equal(r.vegetarian, 'unknown');
  assert.equal(cleanExplanation(null).kind, 'other');
});

test('explains what a translation really says', async () => {
  const ai = fakeAi({
    literal: 'Give me water.',
    tone: 'casual',
    toneNote: 'A little blunt with strangers.',
    notes: ['Add qing at the start to be polite.'],
    alternatives: [
      { text: '請給我一杯水。', label: 'more polite', meaning: 'Please give me a glass of water.' },
      { text: '給我水。', label: 'more casual', meaning: 'Same as the translation.' },
    ],
  });
  await withVisionRelay(ai, async (port) => {
    const r = await post(port, '/v1/meaning', { text: 'Water please', translation: '給我水', source: 'en', target: 'zh-TW' });
    assert.equal(r.status, 200);
    assert.equal(r.body.literal, 'Give me water.');
    assert.equal(r.body.tone, 'casual');
    // An alternative that is the translation itself is dropped.
    assert.deepEqual(r.body.alternatives.map((a) => a.text), ['請給我一杯水。']);
    assert.match(ai.calls[0].contents[0].parts[0].text, /Write every explanation in English/);
    assert.equal((await post(port, '/v1/meaning', { text: 'Water please', source: 'en', target: 'zh-TW' })).status, 400);
  });
});

test('photo routes need the token, a body and a vision service', async () => {
  await withVisionRelay(fakeAi({ blocks: [] }), async (port) => {
    assert.equal((await post(port, '/v1/image', { image: 'A', target: 'en' }, 'wrong-token-0123456789')).status, 401);
    assert.equal((await post(port, '/v1/image', { target: 'en' })).status, 400);
    assert.equal((await post(port, '/v1/explain', { text: '  ', target: 'en' })).status, 400);
  });
  await withVisionRelay(fakeAi(new Error('quota')), async (port) => {
    const r = await post(port, '/v1/explain', { text: 'hi', target: 'en' });
    assert.equal(r.status, 502);
  });
  const relay = createRelay({ token: TOKEN, providers: {}, log: quiet });
  const port = await relay.listen(0);
  try {
    assert.equal((await post(port, '/v1/explain', { text: 'hi', target: 'en' })).status, 503);
  } finally {
    await relay.close();
  }
});

test('cleanBlocks clamps boxes and the prompt names both languages', () => {
  assert.deepEqual(cleanBlocks({ blocks: [{ text: 'a', translation: 'b', language: 'en', box: [-5, 10, 1200, 20] }] })[0].box, [0, 10, 1000, 20]);
  assert.deepEqual(cleanBlocks(null), []);
  assert.match(imagePrompt({ source: 'ja', target: 'hi' }), /Japanese.*Hindi/s);
});

test('translates the pieces of one picture together', async () => {
  const ai = fakeAi({ translations: ['Bound for Badu', 'Local', 'Platform 1'] });
  await withVisionRelay(ai, async (port) => {
    const r = await post(port, '/v1/texts', { texts: ['開往八堵', '區間', '1月台'], source: 'zh-TW', target: 'en' });
    assert.equal(r.status, 200);
    assert.deepEqual(r.body.translations, ['Bound for Badu', 'Local', 'Platform 1']);
    assert.equal((await post(port, '/v1/texts', { texts: [], target: 'en' })).status, 400);
  });
  await withVisionRelay(fakeAi({ translations: ['only one'] }), async (port) => {
    assert.equal((await post(port, '/v1/texts', { texts: ['a', 'b'], target: 'en' })).status, 502);
  });
});

test('picks the newest stable Flash model', async () => {
  const { pickFlashModel } = await import('../src/vision.js');
  assert.equal(
    pickFlashModel([
      { name: 'models/gemini-2.0-flash', supportedActions: ['generateContent'] },
      { name: 'models/gemini-3.0-flash-lite', supportedActions: ['generateContent'] },
      { name: 'models/gemini-2.5-flash', supportedActions: ['generateContent'] },
      { name: 'models/gemini-2.5-flash-live', supportedActions: ['bidiGenerateContent'] },
      { name: 'models/gemini-3.0-pro', supportedActions: ['generateContent'] },
      { name: 'models/text-embedding-004', supportedActions: ['embedContent'] },
    ]),
    'gemini-2.5-flash',
  );
  assert.equal(pickFlashModel([]), null);
});

test('switches model when the configured one is gone', async () => {
  const { createVision } = await import('../src/vision.js');
  const used = [];
  const ai = {
    models: {
      async generateContent(params) {
        used.push(params.model);
        if (params.model === 'gemini-flash-latest') throw new Error('models/gemini-flash-latest is not found for API version v1');
        return { text: JSON.stringify({ blocks: [] }) };
      },
      async list() {
        return (async function* () {
          yield { name: 'models/gemini-2.5-flash', supportedActions: ['generateContent'] };
        })();
      },
    },
  };
  const vision = createVision({ apiKey: 'x', ai });
  assert.deepEqual((await vision.readImage({ image: 'AAAA', target: 'en' })).blocks, []);
  assert.deepEqual((await vision.readImage({ image: 'AAAA', target: 'en' })).blocks, []);
  assert.deepEqual(used, ['gemini-flash-latest', 'gemini-2.5-flash', 'gemini-2.5-flash']);
});

test('long lists are translated in batches with context, thinking kept minimal', async () => {
  const { createVision, TEXTS_BATCH } = await import('../src/vision.js');
  const calls = [];
  const ai = {
    models: {
      async generateContent(params) {
        calls.push(params);
        const n = Number(params.contents[0].parts[0].text.match(/These (\d+) pieces/)[1]);
        const items = [...params.contents[0].parts[0].text.matchAll(/^\d+\. "(.*)"$/gm)].map((m) => `en:${m[1]}`);
        assert.equal(items.length, n);
        return { text: JSON.stringify({ translations: items }) };
      },
    },
  };
  const texts = Array.from({ length: TEXTS_BATCH * 2 + 5 }, (_, i) => (i % 2 ? `站${i}` : `0${i}:15`));
  const { translations } = await createVision({ apiKey: 'x', ai }).translateTexts({ texts, target: 'en' });
  assert.equal(calls.length, 3);
  assert.deepEqual(translations, texts.map((t) => `en:${t}`));
  assert.match(calls[1].contents[0].parts[0].text, /for context only/);
  assert.equal(calls[0].config.thinkingConfig.thinkingLevel, 'MINIMAL');
});

test('a model that refuses a thinking level gets a budget instead', async () => {
  const { createVision } = await import('../src/vision.js');
  const seen = [];
  const ai = {
    models: {
      async generateContent(params) {
        seen.push(params.config.thinkingConfig);
        if (params.config.thinkingConfig?.thinkingLevel) throw new Error('400 INVALID_ARGUMENT: thinking level is not supported for this model');
        return { text: JSON.stringify({ translations: ['Ruifang'] }) };
      },
    },
  };
  const vision = createVision({ apiKey: 'x', ai });
  assert.deepEqual((await vision.translateTexts({ texts: ['瑞芳'], target: 'en' })).translations, ['Ruifang']);
  assert.deepEqual(seen, [{ thinkingLevel: 'MINIMAL' }, { thinkingBudget: 0 }]);
});

test('picture text goes to a fast model, passing over missing and slow ones', async () => {
  const { createVision } = await import('../src/vision.js');
  const used = [];
  const ai = {
    models: {
      async generateContent(params) {
        used.push(params.model);
        if (params.model === 'lite-missing') throw new Error('404 models/lite-missing is not found');
        if (params.model === 'lite-slow') {
          return new Promise((_, reject) => params.config.abortSignal.addEventListener('abort', () => reject(new Error('aborted'))));
        }
        return { text: JSON.stringify({ translations: ['Shifen'] }) };
      },
    },
  };
  const { TEXT_TIMEOUT_MS } = await import('../src/vision.js');
  assert.ok(TEXT_TIMEOUT_MS <= 25000);
  const vision = createVision({ apiKey: 'x', ai, textModels: ['lite-missing', 'lite-slow', 'lite-good'] });
  const realSetTimeout = globalThis.setTimeout;
  globalThis.setTimeout = (fn, ms, ...a) => realSetTimeout(fn, Math.min(ms, 20), ...a);
  try {
    assert.deepEqual((await vision.translateTexts({ texts: ['十分'], target: 'en' })).translations, ['Shifen']);
    assert.deepEqual((await vision.translateTexts({ texts: ['十分'], target: 'en' })).translations, ['Shifen']);
  } finally {
    globalThis.setTimeout = realSetTimeout;
  }
  assert.deepEqual(used, ['lite-missing', 'lite-slow', 'lite-good', 'lite-good']);
});

test('text models come from the service list: Flash-Lite newest first, then Flash', async () => {
  const { rankTextModels } = await import('../src/vision.js');
  const g = (n, a = ['generateContent']) => ({ name: `models/${n}`, supportedActions: a });
  assert.deepEqual(
    rankTextModels([
      g('gemini-3.8-flash'),
      g('gemini-3.5-flash-lite'),
      g('gemini-3.8-flash-lite-preview'),
      g('gemini-3.8-flash-live', ['bidiGenerateContent']),
      g('gemini-3.8-pro'),
      g('gemini-3.8-flash-image'),
      g('gemini-3.2-flash-lite'),
    ]),
    ['gemini-3.5-flash-lite', 'gemini-3.2-flash-lite', 'gemini-3.8-flash-lite-preview', 'gemini-3.8-flash'],
  );
});

test('a busy model is asked again, and listed models are used when the first is gone', async () => {
  const { createVision } = await import('../src/vision.js');
  const used = [];
  let busy = 1;
  const ai = {
    models: {
      async generateContent(params) {
        used.push(params.model);
        if (params.model === 'gone-lite') throw new Error('404 This model models/gone-lite is no longer available');
        if (params.model === 'gemini-3.5-flash-lite' && busy-- > 0) throw new Error('{"error":{"code":503,"message":"This model is currently experiencing high demand."}}');
        return { text: JSON.stringify({ translations: ['Pingxi'] }) };
      },
      async list() {
        return (async function* () {
          yield { name: 'models/gemini-3.5-flash-lite', supportedActions: ['generateContent'] };
        })();
      },
    },
  };
  const realSetTimeout = globalThis.setTimeout;
  globalThis.setTimeout = (fn, ms, ...a) => realSetTimeout(fn, Math.min(ms, 5), ...a);
  try {
    const vision = createVision({ apiKey: 'x', ai, textModels: ['gone-lite'] });
    assert.deepEqual((await vision.translateTexts({ texts: ['平溪'], target: 'en' })).translations, ['Pingxi']);
  } finally {
    globalThis.setTimeout = realSetTimeout;
  }
  assert.deepEqual(used, ['gone-lite', 'gemini-3.5-flash-lite', 'gemini-3.5-flash-lite']);
});

test('a batch that fails comes back as nulls while the others are kept', async () => {
  const { createVision, TEXTS_BATCH } = await import('../src/vision.js');
  let n = 0;
  const ai = {
    models: {
      async generateContent(params) {
        const prompt = params.contents[0].parts[0].text;
        const count = Number(prompt.match(/These (\d+) pieces/)[1]);
        if (n++ === 0) throw new Error('400 bad request');
        return { text: JSON.stringify({ translations: Array.from({ length: count }, () => 'ok') }) };
      },
    },
  };
  const texts = Array.from({ length: TEXTS_BATCH + 3 }, (_, i) => `站${i}`);
  const out = await createVision({ apiKey: 'x', ai, textModels: [] }).translateTexts({ texts, target: 'en' });
  assert.equal(out.translations.length, texts.length);
  assert.equal(out.missing, TEXTS_BATCH);
  assert.equal(out.translations[0], null);
  assert.equal(out.translations.at(-1), 'ok');
});
