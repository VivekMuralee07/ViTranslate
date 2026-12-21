import { geminiProvider } from './gemini.js';
import { sarvamProvider } from './sarvam.js';
import { mockProvider } from './mock.js';

/** The providers this relay can serve, from its environment. */
export function createProviders(env) {
  const providers = {};
  if (env.GEMINI_API_KEY) {
    providers.gemini = geminiProvider({ apiKey: env.GEMINI_API_KEY, model: env.GEMINI_MODEL || undefined });
  }
  if (env.SARVAM_API_KEY) providers.sarvam = sarvamProvider({ apiKey: env.SARVAM_API_KEY });
  if (env.RELAY_MOCK === '1') providers.mock = mockProvider();
  return providers;
}
