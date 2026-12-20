// One phone connection. It carries one turn at a time:
//
//   phone → relay  {"type":"start","source":"hi","target":"en","provider":"gemini"}
//   phone → relay  binary frames: 16-bit little-endian PCM, 16 kHz, mono
//   phone → relay  {"type":"end"}            the speaker has finished
//   relay → phone  {"type":"source","text":"…"}        recognised speech, appended
//   relay → phone  {"type":"translation","text":"…"}   translated text, appended
//   relay → phone  binary frames: translated speech, 16-bit PCM, 24 kHz, mono (Gemini only)
//   relay → phone  {"type":"done"}            the turn is complete
//   relay → phone  {"type":"error","message":"…"}
//
// The phone may also send {"type":"cancel"} to drop the current turn.

const MAX_TURN_MS = 90_000;
const IDLE_CLOSE_MS = 5 * 60_000;

export function handleConnection(ws, { providers, log }) {
  let turn = null; // { upstream, startedAt, pending: Buffer[], cancelled }
  let idleTimer = null;

  const send = (msg) => {
    if (ws.readyState === ws.OPEN) ws.send(JSON.stringify(msg));
  };
  const sendAudio = (pcm) => {
    if (ws.readyState === ws.OPEN) ws.send(pcm, { binary: true });
  };
  const fail = (message) => {
    send({ type: 'error', message });
    endTurn();
  };
  const touch = () => {
    clearTimeout(idleTimer);
    idleTimer = setTimeout(() => ws.close(1000, 'idle'), IDLE_CLOSE_MS);
  };

  function endTurn() {
    if (!turn) return;
    clearTimeout(turn.timer);
    turn.cancelled = true;
    turn.upstream?.close();
    turn = null;
  }

  async function startTurn(msg) {
    if (turn) endTurn();
    const provider = providers[msg.provider ?? 'gemini'];
    if (!provider) return fail(`Provider "${msg.provider}" is not configured on this relay`);
    if (typeof msg.source !== 'string' || typeof msg.target !== 'string') {
      return fail('start needs "source" and "target" language codes');
    }
    const mine = { upstream: null, startedAt: Date.now(), pending: [], cancelled: false, ending: false };
    mine.timer = setTimeout(() => {
      if (turn === mine) fail('Turn too long');
    }, MAX_TURN_MS);
    turn = mine;
    try {
      const upstream = await provider.open({
        source: msg.source,
        target: msg.target,
        onSource: (text) => !mine.cancelled && send({ type: 'source', text }),
        onTranslation: (text) => !mine.cancelled && send({ type: 'translation', text }),
        onAudio: (pcm) => !mine.cancelled && sendAudio(pcm),
      });
      if (mine.cancelled) {
        upstream.close();
        return;
      }
      mine.upstream = upstream;
      for (const chunk of mine.pending) upstream.sendAudio(chunk);
      mine.pending = [];
      if (mine.ending) await finish(mine);
    } catch (err) {
      log('error', 'provider open failed', { provider: msg.provider, error: String(err?.message ?? err) });
      if (turn === mine) fail('Could not reach the translation service');
    }
  }

  async function finish(mine) {
    try {
      await mine.upstream.end();
      if (turn !== mine) return;
      log('info', 'turn done', { ms: Date.now() - mine.startedAt });
      send({ type: 'done' });
      endTurn();
    } catch (err) {
      log('error', 'turn failed', { error: String(err?.message ?? err) });
      if (turn === mine) fail('The translation service failed');
    }
  }

  ws.on('message', (data, isBinary) => {
    touch();
    if (isBinary) {
      if (!turn || turn.ending) return;
      const chunk = Buffer.from(data);
      if (turn.upstream) turn.upstream.sendAudio(chunk);
      else turn.pending.push(chunk);
      return;
    }
    let msg;
    try {
      msg = JSON.parse(data.toString());
    } catch {
      return fail('Bad message');
    }
    switch (msg.type) {
      case 'start':
        startTurn(msg);
        break;
      case 'end':
        if (!turn || turn.ending) return;
        turn.ending = true;
        if (turn.upstream) finish(turn);
        break;
      case 'cancel':
        endTurn();
        break;
      default:
        fail(`Unknown message type "${msg.type}"`);
    }
  });

  ws.on('close', () => {
    clearTimeout(idleTimer);
    endTurn();
  });
  ws.on('error', () => endTurn());
  touch();
  send({ type: 'ready', providers: Object.keys(providers) });
}
