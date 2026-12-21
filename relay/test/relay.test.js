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
    assert.deepEqual(await res.json(), { ok: true, protocol: 1, providers: ['mock'] });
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
