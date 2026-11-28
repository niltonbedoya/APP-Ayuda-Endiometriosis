import { readFileSync } from 'node:fs';
import { join, resolve } from 'node:path';

/** Curated knowledge content (P7-S1) shared with the apps; the source of truth, never edited here. */
const KNOWLEDGE_DIR = resolve(import.meta.dirname, '../../../shared/contracts/catalog/knowledge');

/** The raw `<locale>.json` file, unparsed: tests hold it to `KnowledgeContentSchema` themselves. */
export function loadKnowledgeFile(locale: string): unknown {
  return JSON.parse(readFileSync(join(KNOWLEDGE_DIR, `${locale}.json`), 'utf8')) as unknown;
}
