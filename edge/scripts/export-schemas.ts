// Writes shared/contracts/schemas/*.schema.json from the Zod contracts: `npm run export:schemas`.
import { mkdirSync, readdirSync, rmSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { renderJsonSchemas, SCHEMAS_DIR } from './json-schemas.ts';

const files = renderJsonSchemas();
mkdirSync(SCHEMAS_DIR, { recursive: true });
for (const stale of readdirSync(SCHEMAS_DIR)) {
  if (stale.endsWith('.schema.json') && !files.has(stale)) rmSync(join(SCHEMAS_DIR, stale));
}
for (const [file, content] of files) writeFileSync(join(SCHEMAS_DIR, file), content);
console.log(`Exported ${files.size} JSON Schemas to ${SCHEMAS_DIR}`);
