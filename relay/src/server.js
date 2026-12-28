// ViTranslate relay: the phone streams one conversational turn of audio here, and the
// relay forwards it to an online translation provider that needs an API key. The keys
// stay on the server and never ship in the app.
//
// Privacy: audio and text pass through in memory only. Logs carry timings and errors,
// never transcripts or audio.

import http from 'node:http';
import { timingSafeEqual } from 'node:crypto';
import { pathToFileURL } from 'node:url';
import { WebSocketServer } from 'ws';
import { createProviders } from './providers/index.js';
import { handleConnection } from './connection.js';
import { createVision } from './vision.js';

export const PROTOCOL_VERSION = 1;
/** A phone photo, downscaled and base64-encoded, is well under this. */
const MAX_BODY_BYTES = 8 * 1024 * 1024;

/**
 * Builds the relay. `providers` maps a provider name to an object with
 * `open({ source, target, onSource, onTranslation, onAudio })`; see providers/index.js.
 * `vision`, when set, answers POST /v1/image, /v1/texts, /v1/explain and /v1/meaning; see vision.js.
 */
export function createRelay({ token, providers, vision = null, log = defaultLog, maxConnections = 20 }) {
  if (!token || token.length < 16) {
    throw new Error('RELAY_TOKEN must be set to a random string of at least 16 characters');
  }
  const expected = Buffer.from(`Bearer ${token}`);

  const authorized = (req) => {
    const given = Buffer.from(req.headers.authorization ?? '');
    return given.length === expected.length && timingSafeEqual(given, expected);
  };

  const server = http.createServer((req, res) => {
    if (req.url === '/healthz') {
      res.writeHead(200, { 'content-type': 'application/json' });
      res.end(JSON.stringify({ ok: true, protocol: PROTOCOL_VERSION, providers: Object.keys(providers), vision: Boolean(vision) }));
      return;
    }
    const path = new URL(req.url, 'http://relay').pathname;
    const routes = { [`/v${PROTOCOL_VERSION}/image`]: 'readImage', [`/v${PROTOCOL_VERSION}/explain`]: 'explain', [`/v${PROTOCOL_VERSION}/texts`]: 'translateTexts', [`/v${PROTOCOL_VERSION}/meaning`]: 'meaning' };
    if (req.method === 'POST' && routes[path]) {
      handlePost(req, res, routes[path]);
      return;
    }
    res.writeHead(404).end();
  });

  const reply = (res, status, body) => {
    res.writeHead(status, { 'content-type': 'application/json' });
    res.end(JSON.stringify(body));
  };

  async function handlePost(req, res, action) {
    if (!authorized(req)) {
      log('warn', 'rejected request: bad token');
      reply(res, 401, { error: 'Bad token' });
      return;
    }
    if (!vision) {
      reply(res, 503, { error: 'Photo translation needs GEMINI_API_KEY on the relay' });
      return;
    }
    const chunks = [];
    let size = 0;
    for await (const chunk of req) {
      size += chunk.length;
      if (size > MAX_BODY_BYTES) {
        reply(res, 413, { error: 'The picture is too large' });
        req.destroy();
        return;
      }
      chunks.push(chunk);
    }
    let body;
    try {
      body = JSON.parse(Buffer.concat(chunks).toString('utf8'));
    } catch {
      reply(res, 400, { error: 'Bad request' });
      return;
    }
    const valid =
      typeof body?.target === 'string' &&
      (action === 'readImage'
        ? typeof body.image === 'string' && body.image.length > 0
        : action === 'translateTexts'
          ? Array.isArray(body.texts) && body.texts.length > 0 && body.texts.length <= 200 && body.texts.every((t) => typeof t === 'string')
          : action === 'meaning'
            ? typeof body.text === 'string' && body.text.trim().length > 0 && typeof body.translation === 'string' && body.translation.trim().length > 0 && typeof body.source === 'string'
            : typeof body.text === 'string' && body.text.trim().length > 0);
    if (!valid) {
      reply(res, 400, { error: 'Bad request' });
      return;
    }
    const started = Date.now();
    try {
      const result =
        action === 'readImage'
          ? await vision.readImage({ image: body.image, mimeType: body.mimeType, source: body.source, target: body.target })
          : action === 'translateTexts'
            ? await vision.translateTexts({ texts: body.texts.map((t) => t.slice(0, 500)), source: body.source, target: body.target })
            : action === 'meaning'
              ? await vision.meaning({ text: body.text.slice(0, 2000), translation: body.translation.slice(0, 2000), source: body.source, target: body.target })
              : await vision.explain({ text: body.text.slice(0, 2000), source: body.source, target: body.target });
      log('info', action, { ms: Date.now() - started, ...(Array.isArray(body?.texts) ? { texts: body.texts.length } : {}) });
      reply(res, 200, result);
    } catch (err) {
      log('error', `${action} failed`, { ms: Date.now() - started, error: String(err?.message ?? err).slice(0, 200) });
      reply(res, 502, { error: 'The online service could not answer. Try again.' });
    }
  }

  const wss = new WebSocketServer({ noServer: true, maxPayload: 256 * 1024 });

  server.on('upgrade', (req, socket, head) => {
    const path = new URL(req.url, 'http://relay').pathname;
    if (path !== `/v${PROTOCOL_VERSION}/translate`) {
      socket.end('HTTP/1.1 404 Not Found\r\n\r\n');
      return;
    }
    if (!authorized(req)) {
      log('warn', 'rejected connection: bad token');
      socket.end('HTTP/1.1 401 Unauthorized\r\n\r\n');
      return;
    }
    if (wss.clients.size >= maxConnections) {
      socket.end('HTTP/1.1 503 Service Unavailable\r\n\r\n');
      return;
    }
    wss.handleUpgrade(req, socket, head, (ws) => handleConnection(ws, { providers, log }));
  });

  return {
    server,
    listen(port) {
      return new Promise((resolve) => server.listen(port, () => resolve(server.address().port)));
    },
    close() {
      for (const client of wss.clients) client.terminate();
      return new Promise((resolve) => server.close(() => resolve()));
    },
  };
}

function defaultLog(level, message, fields = {}) {
  console[level === 'error' ? 'error' : 'log'](JSON.stringify({ level, message, ...fields }));
}

const isMain = import.meta.url === pathToFileURL(process.argv[1] ?? '').href;
if (isMain) {
  const providers = createProviders(process.env);
  if (Object.keys(providers).length === 0) {
    console.error('Set GEMINI_API_KEY and/or SARVAM_API_KEY (or RELAY_MOCK=1 for a local test).');
    process.exit(1);
  }
  const vision = process.env.GEMINI_API_KEY
    ? createVision({ apiKey: process.env.GEMINI_API_KEY, model: process.env.GEMINI_VISION_MODEL || undefined, log: defaultLog })
    : null;
  const relay = createRelay({ token: process.env.RELAY_TOKEN, providers, vision });
  const port = await relay.listen(Number(process.env.PORT ?? 8080));
  defaultLog('info', 'relay listening', { port, providers: Object.keys(providers) });
}
