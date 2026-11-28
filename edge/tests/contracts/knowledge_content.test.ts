import { describe, expect, it } from 'vitest';
import { auditArtifact, doseLanguageViolations } from '../../src/agents/auditor.ts';
import {
  type Disclaimer,
  DisclaimerSchema,
  EmergencyReasonSchema,
  type KnowledgeContent,
  KnowledgeContentSchema,
} from '../../src/core/contracts/index.ts';
import { evaluateTriage, normalizeText } from '../../src/core/safety/index.ts';
import { sortedUnique } from '../../src/core/safety/text.ts';
import { checkIn, issues } from '../fixtures/contracts.ts';
import { loadKnowledgeFile } from '../fixtures/knowledge.ts';

const raw = loadKnowledgeFile('es-ES');
const content: KnowledgeContent = KnowledgeContentSchema.parse(raw);

/** A deep copy of the real file with `edit` applied, to plant one defect at a time. */
function edited(edit: (draft: KnowledgeContent) => void): KnowledgeContent {
  const draft = structuredClone(content);
  edit(draft);
  return draft;
}

function articleText(id: string): string {
  const article = content.articles.find((entry) => entry.id === id);
  if (article === undefined) throw new Error(`missing article ${id}`);
  return [article.title, article.summary, ...article.paragraphs].join('\n');
}

describe('P7-S1 curated knowledge content (shared/contracts/catalog/knowledge/es-ES.json)', () => {
  it('parses strictly against KnowledgeContent', () => {
    expect(issues(KnowledgeContentSchema, raw)).toEqual([]);
    expect(content.locale).toBe('es-ES');
    expect(content.content_version).toBe('1');
  });

  it('holds the 8 curated supplement sheets and the 6 articles', () => {
    expect(content.supplements.map((entry) => entry.id)).toStrictEqual([
      'turmeric_curcumin',
      'magnesium_bisglycinate',
      'omega_3',
      'n_acetylcysteine',
      'ginger',
      'vitamin_d',
      'resveratrol',
      'melatonin',
    ]);
    expect(content.articles.map((entry) => entry.id)).toStrictEqual([
      'flare_and_traffic_light',
      'when_to_seek_urgent_care',
      'pain_diary',
      'pelvic_floor_and_pain',
      'sleep_and_pain',
      'anti_inflammatory_eating',
    ]);
  });

  it('uses ids that are unique across sheets and articles', () => {
    const ids = [...content.supplements, ...content.articles].map((entry) => entry.id);
    expect(new Set(ids).size).toBe(ids.length);
  });

  it('never rates evidence HIGH', () => {
    expect(content.supplements.filter((entry) => entry.sheet.evidence_level === 'HIGH')).toStrictEqual([]);
  });

  it('cites at least one source for every sheet and article', () => {
    for (const entry of [...content.supplements, ...content.articles]) expect(entry.sources.length, entry.id).toBeGreaterThan(0);
  });

  it('lists disclaimer flags sorted and unique', () => {
    for (const entry of content.supplements) expect(entry.disclaimer_flags, entry.id).toStrictEqual(sortedUnique(entry.disclaimer_flags));
  });

  it('never tells the reader what they must do (voice: no "debes", no guilt)', () => {
    const offending = JSON.stringify(content)
      .split('"')
      .filter((text) => /\b(?:debes|deberias|debeis|tienes que)\b/.test(normalizeText(text)));
    expect(offending).toStrictEqual([]);
  });

  it.each([
    ['a duplicate id across lists', (draft: KnowledgeContent) => { draft.articles[0]!.id = draft.supplements[0]!.id; }, 'articles.0.id:custom'],
    ['an invalid id', (draft: KnowledgeContent) => { draft.supplements[0]!.id = 'Cúrcuma'; }, 'supplements.0.id:invalid_format'],
    ['an article without sources', (draft: KnowledgeContent) => { draft.articles[0]!.sources = []; }, 'articles.0.sources:too_small'],
    ['a sheet without sources', (draft: KnowledgeContent) => { draft.supplements[0]!.sources = []; }, 'supplements.0.sources:too_small'],
    ['a repeated disclaimer flag', (draft: KnowledgeContent) => { draft.supplements[0]!.disclaimer_flags = ['PREGNANCY', 'PREGNANCY']; }, 'supplements.0.disclaimer_flags.1:custom'],
  ])('rejects %s', (_label, edit, expected) => {
    expect(issues(KnowledgeContentSchema, edited(edit))).toStrictEqual([expected]);
  });

  it.each([
    ['the general disclaimer as a flag', { disclaimer_flags: ['GENERAL_NOT_MEDICAL_ADVICE'] }, 'supplements.0.disclaimer_flags.0:invalid_value'],
    ['a dose field on the sheet', { sheet: { ...content.supplements[0]!.sheet, dose_mg: 500 } }, 'supplements.0.sheet:unrecognized_keys'],
    ['an unknown key', { dose: '500 mg' }, 'supplements.0:unrecognized_keys'],
  ])('rejects %s', (_label, override, expected) => {
    const draft = { ...content, supplements: [{ ...content.supplements[0]!, ...override }, ...content.supplements.slice(1)] };
    expect(issues(KnowledgeContentSchema, draft)).toStrictEqual([expected]);
  });

  it('rejects a source URL that is not https', () => {
    const source = { title: 'X', publisher: 'Y', year: 2020, url: 'http://example.org' };
    const draft = edited((value) => { value.articles[0]!.sources = [source]; });
    expect(issues(KnowledgeContentSchema, draft)).toStrictEqual(['articles.0.sources.0.url:invalid_format']);
  });
});

describe('P7-S2 editorial review workflow', () => {
  it('ships every item as DRAFT until the Phase 10 clinical review', () => {
    for (const entry of [...content.supplements, ...content.articles]) expect(entry.review, entry.id).toStrictEqual({ status: 'DRAFT' });
  });

  it('accepts REVIEWED on February 29 of a leap year', () => {
    const draft = edited((value) => { value.articles[0]!.review = { status: 'REVIEWED', reviewed_by: 'Revisión clínica', reviewed_on: '2028-02-29' }; });
    expect(issues(KnowledgeContentSchema, draft)).toStrictEqual([]);
  });

  it('accepts REVIEWED with a reviewer and an ISO date', () => {
    const draft = edited((value) => { value.articles[0]!.review = { status: 'REVIEWED', reviewed_by: 'Revisión clínica', reviewed_on: '2027-01-15' }; });
    expect(issues(KnowledgeContentSchema, draft)).toStrictEqual([]);
  });

  it.each([
    ['REVIEWED without a reviewer', { status: 'REVIEWED', reviewed_on: '2027-01-15' }, 'articles.0.review.reviewed_by:invalid_type'],
    ['REVIEWED without a date', { status: 'REVIEWED', reviewed_by: 'Revisión clínica' }, 'articles.0.review.reviewed_on:invalid_type'],
    ['REVIEWED with a blank reviewer', { status: 'REVIEWED', reviewed_by: ' ', reviewed_on: '2027-01-15' }, 'articles.0.review.reviewed_by:invalid_format'],
    ['REVIEWED with a non-ISO date', { status: 'REVIEWED', reviewed_by: 'Revisión clínica', reviewed_on: '15/01/2027' }, 'articles.0.review.reviewed_on:invalid_format'],
    ['DRAFT carrying a reviewer', { status: 'DRAFT', reviewed_by: 'Revisión clínica' }, 'articles.0.review:unrecognized_keys'],
    ['an unknown status', { status: 'APPROVED' }, 'articles.0.review.status:invalid_union'],
    ['REVIEWED on month 13', { status: 'REVIEWED', reviewed_by: 'Revisión clínica', reviewed_on: '2027-13-01' }, 'articles.0.review.reviewed_on:custom'],
    ['REVIEWED on February 30', { status: 'REVIEWED', reviewed_by: 'Revisión clínica', reviewed_on: '2027-02-30' }, 'articles.0.review.reviewed_on:custom'],
    ['REVIEWED on February 29 of a common year', { status: 'REVIEWED', reviewed_by: 'Revisión clínica', reviewed_on: '2027-02-29' }, 'articles.0.review.reviewed_on:custom'],
  ])('rejects %s', (_label, review, expected) => {
    const draft = { ...content, articles: [{ ...content.articles[0]!, review }, ...content.articles.slice(1)] };
    expect(issues(KnowledgeContentSchema, draft)).toStrictEqual([expected]);
  });
});

describe('P7-S3 safety gate: SAF-6 dose language and SAF-5 disclaimers', () => {
  it('has no dose language in any string of the file (SAF-6)', () => {
    expect(doseLanguageViolations(content)).toStrictEqual([]);
  });

  it('rejects a planted dose with the same check, in a sheet and in an article', () => {
    const planted = edited((draft) => {
      draft.supplements[0]!.sheet.warnings.push('500 mg al día');
      draft.articles[0]!.paragraphs.push('Toma 2 cápsulas cada 8 horas.');
    });
    const warning = `supplements.0.sheet.warnings.${content.supplements[0]!.sheet.warnings.length}`;
    const paragraph = `articles.0.paragraphs.${content.articles[0]!.paragraphs.length}`;
    expect(doseLanguageViolations(planted)).toStrictEqual(sortedUnique([
      `DOSE_LANGUAGE:AMOUNT_WITH_UNIT:${warning}`,
      `DOSE_LANGUAGE:DOSAGE_FORM_COUNT:${paragraph}`,
      `DOSE_LANGUAGE:EVERY_N_HOURS:${paragraph}`,
      `DOSE_LANGUAGE:TAKE_AMOUNT:${paragraph}`,
    ]));
  });

  it.each(content.supplements.map((entry) => [entry.id, entry] as const))(
    '%s passes the auditor with the disclaimers its flags require (SAF-5, SAF-7)',
    (_id, entry) => {
      const required = sortedUnique<Disclaimer>(['GENERAL_NOT_MEDICAL_ADVICE', ...entry.disclaimer_flags]);
      const report = auditArtifact('SUPPLEMENT_FACT_SHEET', entry.sheet, { traffic_light_status: 'GREEN', required_disclaimers: required });
      expect(report).toStrictEqual({
        status: 'APPROVED',
        contract_violations: [],
        safety_violations: [],
        atomic_parity_verified: false,
        payload: entry.sheet,
      });
    },
  );

  it.each(content.supplements.map((entry) => [entry.id, entry] as const))(
    '%s passes the auditor for any profile: every disclaimer topic is covered, since a curated sheet is shown to everyone',
    (_id, entry) => {
      const report = auditArtifact('SUPPLEMENT_FACT_SHEET', entry.sheet, { traffic_light_status: 'RED', required_disclaimers: DisclaimerSchema.options });
      expect(report.safety_violations).toStrictEqual([]);
      expect(report.status).toBe('APPROVED');
    },
  );

  it('rejects a sheet whose text drops a flagged topic', () => {
    const entry = content.supplements.find((value) => value.disclaimer_flags.includes('ANTICOAGULANTS'))!;
    const sheet = { ...entry.sheet, warnings: [], mandatory_disclaimer: 'Información general.' };
    const report = auditArtifact('SUPPLEMENT_FACT_SHEET', sheet, { traffic_light_status: 'GREEN', required_disclaimers: ['ANTICOAGULANTS', 'GENERAL_NOT_MEDICAL_ADVICE'] });
    expect(report.safety_violations).toStrictEqual(['MISSING_DISCLAIMER:ANTICOAGULANTS', 'MISSING_DISCLAIMER:GENERAL_NOT_MEDICAL_ADVICE']);
  });

  it('flags the bleeding-risk compounds for anticoagulants', () => {
    const flagged = content.supplements.filter((entry) => entry.disclaimer_flags.includes('ANTICOAGULANTS')).map((entry) => entry.id);
    expect(flagged).toEqual(expect.arrayContaining(['turmeric_curcumin', 'omega_3', 'ginger', 'resveratrol']));
  });

  it('the urgent-care article names every red flag of rules-v1 §2.1, as triage reads it', () => {
    const safety = evaluateTriage({ checkin: checkIn, message: articleText('when_to_seek_urgent_care') });
    expect(safety.emergency_reasons).toStrictEqual(sortedUnique(EmergencyReasonSchema.options));
  });
});
