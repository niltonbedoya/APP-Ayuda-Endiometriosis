import { describe, expect, it } from 'vitest';
import { SupplementFactSheetSchema } from '../../src/core/contracts/index.ts';
import { issues, supplementFactSheet } from '../fixtures/contracts.ts';

describe('SupplementFactSheet contract', () => {
  it('accepts a valid fact sheet', () => {
    expect(issues(SupplementFactSheetSchema, supplementFactSheet)).toEqual([]);
  });

  it.each([
    ['an empty mandatory disclaimer', { mandatory_disclaimer: '' }, 'mandatory_disclaimer:invalid_format'],
    ['a blank mandatory disclaimer', { mandatory_disclaimer: '  ' }, 'mandatory_disclaimer:invalid_format'],
    ['an unknown evidence level', { evidence_level: 'ANECDOTAL' }, 'evidence_level:invalid_value'],
    ['a dose field', { dose_mg: 500 }, ':unrecognized_keys'],
  ])('rejects %s', (_label, override, expected) => {
    expect(issues(SupplementFactSheetSchema, { ...supplementFactSheet, ...override })).toEqual([expected]);
  });

  it('requires the mandatory disclaimer', () => {
    const { mandatory_disclaimer: _omitted, ...withoutDisclaimer } = supplementFactSheet;
    expect(issues(SupplementFactSheetSchema, withoutDisclaimer)).toEqual(['mandatory_disclaimer:invalid_type']);
  });
});
