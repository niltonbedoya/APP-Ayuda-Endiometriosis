import { readdirSync, readFileSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { describe, expect, it } from 'vitest';
import { glossaryMatcher, glossaryTerms, termPattern } from '../fixtures/glossary.ts';
import { normalizeText } from '../../src/core/safety/text.ts';
import { NOTICE_MESSAGES, PRODUCTION_SPECIALISTS, SYSTEM_PREAMBLE } from '../../src/agents/index.ts';
import { legalTextEntries } from '../../src/legal/index.ts';

/**
 * WEL-6: no user-facing text, prompt, schema or store listing names a disease or uses diagnostic language. The
 * glossary of `spec-delta.md` is the data (see `fixtures/glossary.ts`); this test scans every input with it:
 * the Android string resources, the iOS string catalog, the edge system prompts and notice messages, the exercise
 * catalog, the store listing drafts and the public legal texts (`src/legal/`, M6).
 *
 * ONE exception: the static "Cuándo consultar" page (WEL-1) keeps its mandated sentence, allowlisted by key.
 */
const REPO = resolve(import.meta.dirname, '../../..');
const STRINGS_XML = join(REPO, 'android/app/src/main/res/values/strings.xml');
const XCSTRINGS = join(REPO, 'ios/AyudaEndo/Resources/Localizable.xcstrings');
const CATALOG = join(REPO, 'shared/contracts/catalog/exercises.json');
const INFUSIONS = join(REPO, 'shared/contracts/catalog/infusions.json');
const STORE_DIR = join(REPO, 'docs/store');

/** The only allowed glossary use: the help page's mandated sentence, by key, with its exact text. */
const HELP_PAGE_ALLOWLIST: Readonly<Record<string, string>> = {
  help_emergency: 'Si crees que se trata de una urgencia, llama al 112.',
};

type Entry = readonly [source: string, text: string];

function decodeXml(raw: string): string {
  return raw
    .replace(/\\n/g, ' ')
    .replace(/\\(['"@?])/g, '$1')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&quot;/g, '"')
    .replace(/&apos;/g, "'")
    .replace(/&amp;/g, '&');
}

/** `<key>` for strings, `<key>[index]` for array items and `<key>.<quantity>` for plurals. */
function androidStrings(): Map<string, string> {
  const xml = readFileSync(STRINGS_XML, 'utf8').replace(/<!--[\s\S]*?-->/g, '');
  const entries = new Map<string, string>();
  for (const m of xml.matchAll(/<string\s+name="([^"]+)"[^>]*>([\s\S]*?)<\/string>/g)) entries.set(m[1]!, decodeXml(m[2]!));
  for (const m of xml.matchAll(/<string-array\s+name="([^"]+)"[^>]*>([\s\S]*?)<\/string-array>/g)) {
    [...m[2]!.matchAll(/<item>([\s\S]*?)<\/item>/g)].forEach((item, i) => entries.set(`${m[1]}[${i}]`, decodeXml(item[1]!)));
  }
  for (const m of xml.matchAll(/<plurals\s+name="([^"]+)"[^>]*>([\s\S]*?)<\/plurals>/g)) {
    for (const item of m[2]!.matchAll(/<item\s+quantity="([^"]+)">([\s\S]*?)<\/item>/g)) {
      entries.set(`${m[1]}.${item[1]}`, decodeXml(item[2]!));
    }
  }
  return entries;
}

function* unitValues(node: unknown, path: string): Generator<Entry> {
  if (typeof node !== 'object' || node === null) return;
  for (const [key, child] of Object.entries(node)) {
    if (key === 'value' && typeof child === 'string') yield [path, child];
    else yield* unitValues(child, key === 'stringUnit' ? path : `${path}.${key}`);
  }
}

function iosStrings(): Map<string, string> {
  const catalog = JSON.parse(readFileSync(XCSTRINGS, 'utf8')) as { strings: Record<string, unknown> };
  const entries = new Map<string, string>();
  for (const [key, entry] of Object.entries(catalog.strings)) {
    for (const [path, value] of unitValues(entry, key)) entries.set(path.replace('.localizations.es', '').replace('.variations.plural', ''), value);
  }
  return entries;
}

function* jsonStrings(value: unknown, path: string): Generator<Entry> {
  if (typeof value === 'string') yield [path, value];
  else if (Array.isArray(value)) for (const [i, item] of value.entries()) yield* jsonStrings(item, `${path}[${i}]`);
  else if (typeof value === 'object' && value !== null) {
    for (const [key, item] of Object.entries(value)) yield* jsonStrings(item, `${path}.${key}`);
  }
}

function storeListings(): Entry[] {
  const files = readdirSync(STORE_DIR).filter((file) => file.endsWith('.md'));
  return files.map((file) => [`docs/store/${file}`, readFileSync(join(STORE_DIR, file), 'utf8')] as const);
}

/** The key a string-resource entry belongs to: `exercise_x_cues[0]` → `exercise_x_cues`, `days_count.one` → `days_count`. */
const baseKey = (source: string): string => source.replace(/\[\d+\]$/, '').replace(/\.[a-z]+$/, '');

function violations(entries: Iterable<Entry>, allowlist: Readonly<Record<string, string>> = {}): string[] {
  const matcher = glossaryMatcher();
  const found: string[] = [];
  for (const [source, text] of entries) {
    if (Object.hasOwn(allowlist, baseKey(source))) continue;
    for (const term of matcher.matches(text)) found.push(`${source}: ${term}`);
  }
  return found;
}

describe('WEL-6: the glossary is read from spec-delta.md', () => {
  it('holds the disease and diagnostic terms, and skips the context-dependent ones', () => {
    const terms = glossaryTerms();
    for (const term of ['endometriosis', 'patología', 'enfermedad', 'dolor', 'EVA', 'sangrado', 'síntoma', 'crisis', 'brote', 'riesgo', 'triaje', 'urgencia', 'señal de alarma', 'prescripción', 'contraindicado', 'suelo pélvico terapéutico', 'descompresión lumbopélvica', 'miofascial', 'suplemento', 'fitoterapia', 'dosis', 'fármaco', 'informe médico', 'ginecóloga']) {
      expect(terms).toContain(term);
    }
    expect(terms.some((term) => term.includes('antiinflamatorio'))).toBe(false);
  });

  it.each([
    ['Dolores de cabeza', 'dolor'],
    ['SÍNTOMAS', 'síntoma'],
    ['sangrados', 'sangrado'],
    ['una crisis', 'crisis'],
    ['brotes', 'brote'],
    ['Riesgos', 'riesgo'],
    ['enfermedades', 'enfermedad'],
    ['patologías', 'patología'],
    ['Endometriosis', 'endometriosis'],
    ['escala EVA', 'EVA'],
    ['triaje', 'triaje'],
    ['Urgencias', 'urgencia'],
    ['señales de alarma', 'señal de alarma'],
    ['prescripciones', 'prescripción'],
    ['contraindicada', 'contraindicado'],
    ['contraindicados', 'contraindicado'],
    ['suelo pélvico terapéutico', 'suelo pélvico terapéutico'],
    ['descompresión lumbopélvica', 'descompresión lumbopélvica'],
    ['masaje miofascial', 'miofascial'],
    ['suplementos', 'suplemento'],
    ['fitoterapia', 'fitoterapia'],
    ['dosis', 'dosis'],
    ['fármacos', 'fármaco'],
    ['informes médicos', 'informe médico'],
    ['ginecólogo', 'ginecóloga'],
    ['ginecólogas', 'ginecóloga'],
  ])('matches %j as %j (case, accents and inflections)', (text, term) => {
    expect(glossaryMatcher().matches(text)).toContain(term);
  });

  it.each(['nueva', 'evaluar', 'dolorosamente', 'brotado', 'crisol', 'suelo pélvico', 'molestia física', 'flujo menstrual'])(
    'does not match %j (whole words only)',
    (text) => {
      expect(glossaryMatcher().matches(text)).toEqual([]);
    },
  );

  it('matches on the normalized text, like the auditor', () => {
    expect(termPattern('señal de alarma').test(normalizeText('Señales de ALARMA'))).toBe(true);
  });
});

describe('WEL-6: no glossary term in user-facing copy', () => {
  it('the Android string resources use none, except the help page sentence', () => {
    expect(violations(androidStrings(), HELP_PAGE_ALLOWLIST)).toEqual([]);
  });

  it('the iOS string catalog uses none, except the help page sentence', () => {
    expect(violations(iosStrings(), HELP_PAGE_ALLOWLIST)).toEqual([]);
  });

  it('the edge system prompts use none: the preamble and every specialist prompt', () => {
    const prompts: Entry[] = [
      ['SYSTEM_PREAMBLE', SYSTEM_PREAMBLE],
      ...PRODUCTION_SPECIALISTS.map((agent): Entry => [`${agent.requestType}.systemPrompt`, agent.systemPrompt]),
    ];
    expect(violations(prompts)).toEqual([]);
  });

  it('the edge notice messages, its only user-facing copy, use none', () => {
    expect(violations(Object.entries(NOTICE_MESSAGES).map(([code, text]): Entry => [`NOTICE_MESSAGES.${code}`, text]))).toEqual([]);
  });

  it('the exercise catalog uses none', () => {
    expect(violations(jsonStrings(JSON.parse(readFileSync(CATALOG, 'utf8')), 'exercises.json'))).toEqual([]);
  });

  it('the infusion catalog uses none', () => {
    expect(violations(jsonStrings(JSON.parse(readFileSync(INFUSIONS, 'utf8')), 'infusions.json'))).toEqual([]);
  });

  it('the store listing drafts exist and use none', () => {
    const listings = storeListings();
    expect(listings.length).toBeGreaterThan(0);
    expect(violations(listings)).toEqual([]);
  });

  it('the public legal texts (privacy policy, terms and wellness disclaimer) use none', () => {
    const entries = legalTextEntries();
    expect(entries.length).toBeGreaterThan(40);
    expect(violations(entries)).toEqual([]);
  });

  it('the allowlisted help page keys keep exactly the mandated sentence, on both platforms', () => {
    const android = androidStrings();
    const ios = iosStrings();
    for (const [key, text] of Object.entries(HELP_PAGE_ALLOWLIST)) {
      expect(android.get(key)).toBe(text);
      expect(ios.get(key)).toBe(text);
    }
  });
});

/**
 * Personal reminders, RM4 (S5): the feature says "Recordatorios", never a drug word. The words are data from the
 * shared golden vector `reminder_rules.json` (the same list `ReminderLanguage.FORBIDDEN_TERMS` pins in Kotlin), matched
 * with the WEL-6 rules: whole words, case and accents folded, Spanish inflections. No string is allowlisted.
 */
const REMINDER_VECTOR = join(REPO, 'shared/contracts/vectors/reminder_rules.json');

interface ReminderVector {
  forbidden_terms: string[];
  language_cases: { text: string; expected: string[] }[];
}

const reminderVector = (): ReminderVector => JSON.parse(readFileSync(REMINDER_VECTOR, 'utf8')) as ReminderVector;

function reminderWordViolations(entries: Iterable<Entry>): string[] {
  const matcher = glossaryMatcher(reminderVector().forbidden_terms);
  return [...entries].flatMap(([source, text]) => matcher.matches(text).map((term) => `${source}: ${term}`));
}

describe('RM4: no drug word in user-facing copy (personal reminders)', () => {
  it('the list holds the words the owner ruled out', () => {
    expect(reminderVector().forbidden_terms).toEqual(expect.arrayContaining(['medicación', 'medicamento', 'pastilla', 'dosis']));
  });

  it.each(reminderVector().language_cases)('matches $text like the shared rule', ({ text, expected }) => {
    expect(glossaryMatcher(reminderVector().forbidden_terms).matches(text)).toEqual(expected);
  });

  it('the Android string resources, notification channels included, use none', () => {
    expect(reminderWordViolations(androidStrings())).toEqual([]);
  });

  it('the iOS string catalog uses none', () => {
    expect(reminderWordViolations(iosStrings())).toEqual([]);
  });

  it('the store listing drafts and the public legal texts use none', () => {
    expect(reminderWordViolations([...storeListings(), ...legalTextEntries()])).toEqual([]);
  });
});

/**
 * S10 (decision D4): infusions are described by moment, taste and preparation, never by an effect on the body. The
 * glossary covers disease and diagnostic terms; these are the health-claim words an infusion section must not use.
 */
describe('WEL-6 / D4: the infusion copy makes no health claim', () => {
  const CLAIM = /digest|depur|detox|limpie|h[ií]gado|hormon|antiinflam|inflamaci|sanar|curar|benefici|propiedad|medicinal|remedio|terap|fitoterapia|suplemento|dosis|f[aá]rmaco|aliv|calmante|relajante|dormir|sue[ñn]o|adelgaz|quemagrasa/i;
  const infusionEntries = (strings: Map<string, string>): Entry[] => [...strings].filter(([key]) => key.startsWith('infusion'));

  it('the Android infusion strings exist and use none', () => {
    const entries = infusionEntries(androidStrings());
    expect(entries.length).toBeGreaterThan(100);
    expect(entries.filter(([, text]) => CLAIM.test(text))).toEqual([]);
  });

  it('the iOS infusion strings exist and use none', () => {
    const entries = infusionEntries(iosStrings());
    expect(entries.length).toBeGreaterThan(100);
    expect(entries.filter(([, text]) => CLAIM.test(text))).toEqual([]);
  });

  it('no plant sold for medicinal effects is in the catalog', () => {
    const ids = (JSON.parse(readFileSync(INFUSIONS, 'utf8')) as { infusions: { id: string }[] }).infusions.map((i) => i.id);
    expect(ids.filter((id) => /thistle|dandelion|chasteberry|licorice|wort|senna|star_anise/.test(id))).toEqual([]);
  });
});
