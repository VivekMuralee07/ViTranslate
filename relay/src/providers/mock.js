// A stand-in provider for trying the app and relay without API keys (RELAY_MOCK=1).
// It "translates" by reporting how much audio it heard and returns a short beep.

export function mockProvider() {
  return {
    async open({ source, target, onSource, onTranslation, onAudio }) {
      let bytes = 0;
      return {
        sendAudio(pcm) {
          bytes += pcm.length;
        },
        async end() {
          const seconds = (bytes / 32000).toFixed(1);
          onSource(`[${source}] ${seconds} s of speech`);
          onTranslation(`[${target}] translation of ${seconds} s of speech`);
          onAudio(beep(24000, 0.25));
        },
        close() {},
      };
    },
  };
}

function beep(rate, seconds) {
  const n = Math.round(rate * seconds);
  const buf = Buffer.alloc(n * 2);
  for (let i = 0; i < n; i++) {
    buf.writeInt16LE(Math.round(Math.sin((2 * Math.PI * 660 * i) / rate) * 6000), i * 2);
  }
  return buf;
}
