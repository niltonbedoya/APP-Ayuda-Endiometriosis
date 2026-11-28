import { describe, expect, it } from 'vitest';
import { TriageInputSchema } from '../../src/core/contracts/index.ts';
import { evaluateTriage, normalizeText } from '../../src/core/safety/index.ts';
import { checkIn } from '../fixtures/contracts.ts';
import { triageCases } from '../fixtures/vectors.ts';

describe('SAF-1 triage golden vectors', () => {
  it('loads the shared vectors', () => {
    expect(triageCases.length).toBeGreaterThan(0);
  });

  it.each(triageCases)('$name', ({ input, expected }) => {
    expect(evaluateTriage(TriageInputSchema.parse(input))).toStrictEqual(expected);
  });
});

describe('SAF-1 message matching', () => {
  it('reports a red flag after a negated occurrence of the same phrase', () => {
    const result = evaluateTriage({ checkin: checkIn, message: 'Ayer no tenia fiebre pero hoy tengo fiebre alta' });
    expect(result.emergency_reasons).toStrictEqual(['FEVER']);
  });

  it('matches multi-token phrases only as a contiguous sequence', () => {
    const result = evaluateTriage({ checkin: checkIn, message: 'el abdomen esta duro' });
    expect(result.status).toBe('SAFE');
  });
});

describe('normalizeText', () => {
  it.each([
    ['Esta MAÑANA, me DESMAYÉ!!', 'esta manana me desmaye'],
    ['  Pingüino\t\n  Cúrcuma  ', 'pinguino curcuma'],
    ['Leche-de-avena (100ml)', 'leche de avena 100ml'],
    ['¿¡...!?', ''],
    ['ÑOÑO Ç ÀÈÌÒÙ', 'nono c aeiou'],
    ['Straße', 'stra e'],
    ['Āqua', 'qua'],
    ['fiébre', 'fiebre'],
  ])('normalizes %j to %j', (input, expected) => {
    expect(normalizeText(input)).toBe(expected);
  });
});

describe('SAF-1 phrase matching edge cases', () => {
  it('treats a non-folded letter as a token break, so "ﬁebre" does not match fiebre', () => {
    expect(evaluateTriage({ checkin: checkIn, message: 'tengo ﬁebre' }).status).toBe('SAFE');
  });

  it('matches uppercase Ñ and decomposed accents after folding', () => {
    const result = evaluateTriage({ checkin: checkIn, message: 'MAÑANA me DESMAYÉ' });
    expect(result.emergency_reasons).toStrictEqual(['SYNCOPE']);
  });

  it('only counts whole-token negations', () => {
    const result = evaluateTriage({ checkin: checkIn, message: 'nono tengo fiebre' });
    expect(result.emergency_reasons).toStrictEqual(['FEVER']);
  });
});
