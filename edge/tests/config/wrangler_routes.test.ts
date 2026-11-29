import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { describe, expect, it } from 'vitest';

/**
 * ADR-0010: the Worker answers only on `marea.services-nba.com`, which names no condition (WEL-6). The old host
 * `endometriosis.services-nba.com` was retired on 2026-11-29, once every installed build used the new one.
 */
const WRANGLER = resolve(import.meta.dirname, '../../wrangler.jsonc');

/** wrangler.jsonc with its whole-line `//` comments removed (the file has no other comment form). */
function wranglerConfig(): { routes: Array<{ pattern: string; custom_domain?: boolean }>; workers_dev?: boolean } {
  const json = readFileSync(WRANGLER, 'utf8')
    .split(/\r?\n/)
    .filter((line) => !/^\s*\/\//.test(line))
    .join('\n');
  return JSON.parse(json) as ReturnType<typeof wranglerConfig>;
}

describe('ADR-0010: edge custom domains', () => {
  it('serves only the new host as a custom domain, with workers.dev off', () => {
    const config = wranglerConfig();
    expect(config.routes).toEqual([
      { pattern: 'marea.services-nba.com', custom_domain: true },
    ]);
    expect(config.workers_dev).toBe(false);
  });
});
