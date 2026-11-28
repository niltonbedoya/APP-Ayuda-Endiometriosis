import { readdirSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import { renderJsonSchemas, SCHEMAS_DIR } from '../../scripts/json-schemas.ts';

describe('exported JSON Schemas', () => {
  const fresh = renderJsonSchemas();

  it('commit exactly one file per contract', () => {
    const committed = readdirSync(SCHEMAS_DIR).filter((file) => file.endsWith('.schema.json'));
    expect(committed.sort()).toEqual([...fresh.keys()].sort());
  });

  it.each([...fresh.entries()])('%s matches a fresh export (run `npm run export:schemas`)', (file, content) => {
    const committed = readFileSync(join(SCHEMAS_DIR, file), 'utf8').replaceAll('\r\n', '\n');
    expect(committed).toBe(content);
  });

  it('forbid unknown keys at the root of every exported contract', () => {
    for (const [file, content] of fresh) {
      expect(JSON.parse(content), file).toMatchObject({ type: 'object', additionalProperties: false });
    }
  });
});
