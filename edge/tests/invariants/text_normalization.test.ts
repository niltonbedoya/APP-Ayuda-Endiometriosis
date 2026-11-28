import { describe, expect, it } from 'vitest';
import { IngredientSchema } from '../../src/core/contracts/index.ts';
import { normalizeText } from '../../src/core/safety/index.ts';
import { invalidIngredientNames, textNormalizationCases } from '../fixtures/vectors.ts';

describe('text normalization golden vectors (rules-v1 §2.3)', () => {
  it.each(textNormalizationCases)('$name', ({ input, expected }) => {
    expect(normalizeText(input)).toBe(expected);
  });
});

describe('ingredient names must normalize to a non-empty key', () => {
  it.each(invalidIngredientNames)('rejects %j', (name) => {
    const result = IngredientSchema.safeParse({ name, quantity: 1, unit: 'g', category: 'OTHER' });
    expect(result.success).toBe(false);
  });

  it('accepts a name with at least one letter', () => {
    const result = IngredientSchema.safeParse({ name: 'Jengibre', quantity: 1, unit: 'g', category: 'OTHER' });
    expect(result.success).toBe(true);
  });
});
