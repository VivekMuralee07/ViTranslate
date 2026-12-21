// Streaming providers rarely say "that was everything". After the phone signals the end of
// a turn, wait until output has been quiet for a moment, or until the provider says the
// turn is complete, whichever comes first.

export function createSettler({ quietMs = 1200, maxMs = 12_000, firstOutputMs = 6_000 } = {}) {
  let lastOutputAt = 0;
  let sawOutputAfterEnd = false;
  let ending = false;
  let resolveDone;
  let doneResolved = false;
  const done = new Promise((resolve) => (resolveDone = resolve));
  let timer = null;
  let endAt = 0;

  const finish = () => {
    if (doneResolved) return;
    doneResolved = true;
    clearTimeout(timer);
    resolveDone();
  };

  const check = () => {
    if (!ending || doneResolved) return;
    const now = Date.now();
    const waited = now - endAt;
    const quietFor = now - lastOutputAt;
    if (waited >= maxMs) return finish();
    if (!sawOutputAfterEnd && lastOutputAt === 0 && waited >= firstOutputMs) return finish();
    if ((sawOutputAfterEnd || lastOutputAt > 0) && quietFor >= quietMs) return finish();
    timer = setTimeout(check, 100);
  };

  return {
    /** Call on every piece of output from the provider. */
    output() {
      lastOutputAt = Date.now();
      if (ending) sawOutputAfterEnd = true;
    },
    /** Call when the provider reports the turn complete. */
    complete() {
      if (ending) finish();
    },
    /** Starts waiting; resolves when the turn has settled. */
    end() {
      if (!ending) {
        ending = true;
        endAt = Date.now();
        // Measure quiet from the end of speech, not from output long before it.
        if (lastOutputAt) lastOutputAt = Math.max(lastOutputAt, endAt);
        check();
      }
      return done;
    },
    cancel: finish,
  };
}
