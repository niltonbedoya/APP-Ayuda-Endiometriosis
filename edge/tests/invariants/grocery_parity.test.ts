import { describe, expect, it } from 'vitest';
import { GroceryItemSchema, IngredientSchema } from '../../src/core/contracts/index.ts';
import {
  consolidateGroceries,
  groceryParityViolations,
  roundHalfAwayFromZero,
} from '../../src/core/safety/index.ts';
import { issues } from '../fixtures/contracts.ts';
import { groceryCases } from '../fixtures/vectors.ts';

describe('SAF-4 grocery consolidation golden vectors', () => {
  it('loads the shared vectors', () => {
    expect(groceryCases.length).toBeGreaterThan(0);
  });

  it.each(groceryCases)('$name', ({ input, expected }) => {
    expect(consolidateGroceries(input.days, input.previous)).toStrictEqual(expected);
  });

  it.each(groceryCases)('consolidated list has zero parity violations: $name', ({ input }) => {
    expect(groceryParityViolations(input.days, consolidateGroceries(input.days, input.previous))).toStrictEqual([]);
  });

  it.each(groceryCases)('vector data satisfies the Ingredient and GroceryItem contracts: $name', ({ input, expected }) => {
    const ingredients = input.days.flatMap((day) => day.meals.flatMap((meal) => meal.ingredients));
    for (const value of ingredients) expect(issues(IngredientSchema, value)).toEqual([]);
    for (const value of [...input.previous, ...expected]) expect(issues(GroceryItemSchema, value)).toEqual([]);
  });
});

describe('SAF-4 groceryParityViolations', () => {
  const firstCase = groceryCases[0]!;
  const days = firstCase.input.days;
  const list = consolidateGroceries(days);

  it('detects a missing item', () => {
    const withoutPumpkin = list.filter((entry) => entry.item !== 'calabaza');
    expect(groceryParityViolations(days, withoutPumpkin)).toStrictEqual(['MISSING_ITEM:calabaza:g']);
  });

  it('detects an extra item, including one from a disabled day', () => {
    const extra = { ...list[0]!, item: 'lentejas', display_name: 'Lentejas', quantity: 200 };
    expect(groceryParityViolations(days, [...list, extra])).toStrictEqual(['EXTRA_ITEM:lentejas:g']);
  });

  it('detects a wrong quantity', () => {
    const wrong = list.map((entry) => (entry.item === 'calabaza' ? { ...entry, quantity: 700 } : entry));
    expect(groceryParityViolations(days, wrong)).toStrictEqual(['WRONG_QUANTITY:calabaza:g']);
  });

  it('compares quantities exactly against the rounded sum', () => {
    const offByACent = list.map((entry) => (entry.item === 'calabaza' ? { ...entry, quantity: 750.01 } : entry));
    expect(groceryParityViolations(days, offByACent)).toStrictEqual(['WRONG_QUANTITY:calabaza:g']);
  });

  it('detects a duplicated line', () => {
    expect(groceryParityViolations(days, [...list, list[0]!])).toStrictEqual(['DUPLICATE_ITEM:salmon:g']);
  });

  it('still quantity-checks a duplicated line', () => {
    const duplicate = { ...list[0]!, quantity: 1 };
    expect(groceryParityViolations(days, [...list, duplicate])).toStrictEqual([
      'DUPLICATE_ITEM:salmon:g',
      'WRONG_QUANTITY:salmon:g',
    ]);
  });

  it('reports a missing line when the unit does not match the base unit of the menu', () => {
    const wrongUnit = list.map((entry) => (entry.item === 'cebolla' ? { ...entry, unit: 'g' as const } : entry));
    expect(groceryParityViolations(days, wrongUnit)).toStrictEqual([
      'EXTRA_ITEM:cebolla:g',
      'MISSING_ITEM:cebolla:unit',
    ]);
  });

  it('a tiny total rounds to a zero quantity that still satisfies the contract', () => {
    const tiny = [
      {
        enabled: true,
        meals: [{ name: 'Infusión', ingredients: [{ name: 'Azafrán', quantity: 0.004, unit: 'g', category: 'SPICES' }] }],
      },
    ] as const;
    const [line] = consolidateGroceries(tiny);
    expect(line?.quantity).toBe(0);
    expect(issues(GroceryItemSchema, line)).toEqual([]);
    expect(groceryParityViolations(tiny, consolidateGroceries(tiny))).toStrictEqual([]);
  });
});

describe('roundHalfAwayFromZero (plain doubles, same as Kotlin)', () => {
  it.each([
    [133.3, 133.3],
    [0.125, 0.13],
    [-0.125, -0.13],
    [0.005, 0.01],
    [1.005, 1],
    [-1.005, -1],
    [0.1 + 0.2, 0.3],
    [0.004, 0],
    [1e-7, 0],
    [1.5e21, 1.5e21],
    [0, 0],
  ])('rounds %d to %d with two decimals', (value, expected) => {
    expect(roundHalfAwayFromZero(value, 2)).toBe(expected);
  });

  it('rejects non-finite values', () => {
    expect(() => roundHalfAwayFromZero(Number.NaN, 2)).toThrow(RangeError);
  });
});
