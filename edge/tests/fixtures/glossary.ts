import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { normalizeText } from '../../src/core/safety/text.ts';
import { foldLookalikes } from '../../src/core/contracts/index.ts';

/**
 * WEL-6 glossary, read as data from the single source: the "Do not use" column of the glossary table in
 * `openspec/changes/wellness-repositioning/spec-delta.md`. A word added there is enforced from the next run.
 *
 * Parsing rules:
 * - each cell is split on commas; backticks are dropped (`risk_intensity` reads as the words `risk intensity`);
 * - a term followed by a parenthetical qualifier, such as "antiinflamatorio (as a treatment claim)", depends on
 *   context and cannot be matched lexically, so it is left to review and to the auditor rules.
 */
export const SPEC_DELTA_FILE = resolve(import.meta.dirname, '../../../openspec/changes/wellness-repositioning/spec-delta.md');

export function glossaryTerms(markdown: string = readFileSync(SPEC_DELTA_FILE, 'utf8')): string[] {
  const section = markdown.replaceAll('\r\n', '\n').split('\n## Glossary (WEL-6)')[1];
  if (section === undefined) throw new Error('spec-delta.md has no "## Glossary (WEL-6)" section');
  const body = section.split('\n## ')[0] ?? '';
  const rows = body.split('\n').filter((line) => line.startsWith('|')).slice(2); // header and separator
  const terms = rows.flatMap((row) => {
    const cell = row.split('|')[1] ?? '';
    return cell
      .split(',')
      .map((term) => term.trim())
      .filter((term) => term !== '' && !term.includes('('))
      .map((term) => term.replaceAll('`', ''));
  });
  if (terms.length === 0) throw new Error('the WEL-6 glossary table has no terms');
  return terms;
}

/**
 * One normalized word with its usual Spanish inflections: a word ending in `s` is invariant (`crisis`, `dosis`),
 * a word ending in `a` or `o` takes either gender and the plural (`contraindicado/a/s`, `ginecóloga/o`), a word
 * ending in `e` takes `s` (`brotes`) and a word ending in another consonant takes `es` (`dolores`, `señales`).
 * Words shorter than four letters (`de`, `eva`) only match as written.
 */
function inflected(word: string): string {
  if (word.length < 4 || word.endsWith('s')) return word;
  if (/[ao]$/.test(word)) return `${word.slice(0, -1)}[ao]s?`;
  if (word.endsWith('e')) return `${word}s?`;
  if (/[iu]$/.test(word)) return `${word}s?`;
  return `${word}(?:es)?`;
}

/** Whole-word matcher of a glossary term, on text normalized like the auditor's (case and accents folded). */
export function termPattern(term: string): RegExp {
  const words = normalizeText(term).split(' ');
  return new RegExp(String.raw`\b${words.map(inflected).join(' ')}\b`);
}

export interface GlossaryMatcher {
  /** The glossary terms `text` uses, in glossary order. */
  matches(text: string): string[];
}

export function glossaryMatcher(terms: readonly string[] = glossaryTerms()): GlossaryMatcher {
  const patterns = terms.map((term) => [term, termPattern(term)] as const);
  return {
    matches(text) {
      const normalized = normalizeText(foldLookalikes(text));
      return patterns.filter(([, pattern]) => pattern.test(normalized)).map(([term]) => term);
    },
  };
}
