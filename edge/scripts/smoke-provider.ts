// Live check of the configured LLM provider: `npm run smoke:provider`. Spends a few tokens, so it is
// never run by tests or CI. Keys come from the repo-root `.env` (or the environment) and are never
// printed: the output is only `{ provider, model, ok }`.
import { existsSync, readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { z } from 'zod';
import {
  createProviderFromEnv,
  ProviderConfigError,
  ProviderError,
  type ProviderEnv,
  ProviderExhaustedError,
} from '../src/providers/index.ts';

const ENV_FILE = resolve(import.meta.dirname, '../../.env');
const KEYS: readonly (keyof ProviderEnv)[] = [
  'LLM_PROVIDER',
  'LLM_FALLBACKS',
  'LLM_TIMEOUT_MS',
  ...(['GEMINI', 'ANTHROPIC', 'OPENAI', 'OPENROUTER'] as const).flatMap(
    (prefix) => [`${prefix}_API_KEY`, `${prefix}_MODEL_BASE`, `${prefix}_MODEL_PRO`] as const,
  ),
];

/** Minimal dotenv parser: `KEY=value`, optional `export `, `#` comments, optional matching quotes. */
function parseEnvFile(text: string): Map<string, string> {
  const values = new Map<string, string>();
  for (const rawLine of text.split(/\r?\n/)) {
    const line = rawLine.trim().replace(/^export\s+/, '');
    if (line === '' || line.startsWith('#')) continue;
    const separator = line.indexOf('=');
    if (separator <= 0) continue;
    let value = line.slice(separator + 1).trim();
    if (value.length >= 2 && (value[0] === '"' || value[0] === "'") && value.at(-1) === value[0]) {
      value = value.slice(1, -1);
    }
    values.set(line.slice(0, separator).trim(), value);
  }
  return values;
}

function loadEnv(): ProviderEnv {
  const file = existsSync(ENV_FILE) ? parseEnvFile(readFileSync(ENV_FILE, 'utf8')) : new Map<string, string>();
  const env: Partial<Record<keyof ProviderEnv, string>> = {};
  for (const key of KEYS) {
    const value = process.env[key] ?? file.get(key);
    if (value !== undefined) env[key] = value;
  }
  return env;
}

function failureCode(error: unknown): string {
  if (error instanceof ProviderConfigError) return `config:${error.code}`;
  if (error instanceof ProviderExhaustedError) return `exhausted:${error.lastKind}`;
  if (error instanceof ProviderError) return error.kind;
  return error instanceof Error ? error.name : 'unknown';
}

try {
  const result = await createProviderFromEnv(loadEnv(), { fetch: (url, init) => fetch(url, init) }).generateStructured({
    tier: 'base',
    system: 'You are a connectivity check. Answer only with the requested JSON.',
    messages: [{ role: 'user', content: 'Return {"ok": true}.' }],
    schema: z.strictObject({ ok: z.boolean() }),
    schemaName: 'smoke_check',
    maxOutputTokens: 256,
  });
  console.log(JSON.stringify({ provider: result.provider, model: result.model, ok: result.data.ok }));
} catch (error) {
  console.log(JSON.stringify({ ok: false, error: failureCode(error) }));
  process.exitCode = 1;
}
