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

export const PROTOCOL_VERSION = 1;

/**
 * Builds the relay. `providers` maps a provider name to an object with
 * `open({ source, target, onSource, onTranslation, onAudio })`; see providers/index.js.
 */
export function createRelay({ token, providers, log = defaultLog, maxConnections = 20 }) {
  if (!token || token.length < 16) {
    throw new Error('RELAY_TOKEN must be set to a random string of at least 16 characters');
  }
  const expected = Buffer.from(`Bearer ${token}`);

  const server = http.createServer((req, res) => {
    if (req.url === '/healthz') {
      res.writeHead(200, { 'content-type': 'application/json' });
      res.end(JSON.stringify({ ok: true, protocol: PROTOCOL_VERSION, providers: Object.keys(providers) }));
      return;
    }
    res.writeHead(404).end();
  });

  const wss = new WebSocketServer({ noServer: true, maxPayload: 256 * 1024 });

  server.on('upgrade', (req, socket, head) => {
    const path = new URL(req.url, 'http://relay').pathname;
    if (path !== `/v${PROTOCOL_VERSION}/translate`) {
      socket.end('HTTP/1.1 404 Not Found\r\n\r\n');
      return;
    }
    const given = Buffer.from(req.headers.authorization ?? '');
    if (given.length !== expected.length || !timingSafeEqual(given, expected)) {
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
  const relay = createRelay({ token: process.env.RELAY_TOKEN, providers });
  const port = await relay.listen(Number(process.env.PORT ?? 8080));
  defaultLog('info', 'relay listening', { port, providers: Object.keys(providers) });
}
