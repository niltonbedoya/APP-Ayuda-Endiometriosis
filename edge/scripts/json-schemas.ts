import { resolve } from 'node:path';
import { z } from 'zod';
import { CONTRACT_SCHEMAS } from '../src/core/contracts/index.ts';

/** Committed JSON Schemas consumed by the Kotlin and Swift apps. */
export const SCHEMAS_DIR = resolve(import.meta.dirname, '../../shared/contracts/schemas');

/**
 * Renders every contract as `<Name>.schema.json` content. `io: 'input'` describes what a producer must
 * send, so fields with defaults (RiskProfile flags) are optional on the wire.
 */
export function renderJsonSchemas(): Map<string, string> {
  const files = new Map<string, string>();
  for (const [name, schema] of Object.entries(CONTRACT_SCHEMAS)) {
    const { $schema, ...body } = z.toJSONSchema(schema, { io: 'input', target: 'draft-2020-12' });
    files.set(`${name}.schema.json`, `${JSON.stringify({ $schema, title: name, ...body }, null, 2)}\n`);
  }
  return files;
}
