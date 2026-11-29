import type { BaseUnit, GroceryCategory, GroceryItem, Ingredient, Unit } from '../contracts/index.ts';
import { roundHalfAwayFromZero } from './rounding.ts';
import { compareCodePoints, normalizeText, sortedUnique } from './text.ts';

/** The part of a menu day that grocery consolidation reads; `MenuDay` satisfies it. */
export interface GroceryDayInput {
  readonly enabled: boolean;
  readonly meals: ReadonlyArray<{ readonly name: string; readonly ingredients: readonly Ingredient[] }>;
}

/** The part of a grocery line that the parity check reads. */
export type GroceryLine = Pick<GroceryItem, 'item' | 'unit' | 'quantity'>;

const QUANTITY_DECIMALS = 2;

const TO_BASE: Readonly<Record<Unit, { readonly unit: BaseUnit; readonly factor: number }>> = {
  g: { unit: 'g', factor: 1 },
  kg: { unit: 'g', factor: 1000 },
  ml: { unit: 'ml', factor: 1 },
  l: { unit: 'ml', factor: 1000 },
  unit: { unit: 'unit', factor: 1 },
  tbsp: { unit: 'tbsp', factor: 1 },
  tsp: { unit: 'tsp', factor: 1 },
  clove: { unit: 'clove', factor: 1 },
  bunch: { unit: 'bunch', factor: 1 },
  pinch: { unit: 'pinch', factor: 1 },
};

interface Accumulator {
  readonly item: string;
  readonly display_name: string;
  readonly unit: BaseUnit;
  readonly category: GroceryCategory;
  total: number;
  readonly sources: string[];
}

function lineKey(item: string, unit: BaseUnit): string {
  return `${item}|${unit}`;
}

/** Sums converted quantities per (normalized name, base unit) over enabled days, in input order. */
function accumulate(days: readonly GroceryDayInput[]): Map<string, Accumulator> {
  const lines = new Map<string, Accumulator>();
  for (const day of days) {
    if (!day.enabled) continue;
    for (const meal of day.meals) {
      for (const ingredient of meal.ingredients) {
        const base = TO_BASE[ingredient.unit];
        const item = normalizeText(ingredient.name);
        const key = lineKey(item, base.unit);
        const line = lines.get(key) ?? {
          item,
          display_name: ingredient.name.trim(),
          unit: base.unit,
          category: ingredient.category,
          total: 0,
          sources: [],
        };
        line.total += ingredient.quantity * base.factor;
        line.sources.push(meal.name);
        lines.set(key, line);
      }
    }
  }
  return lines;
}

function compareLines(a: GroceryItem, b: GroceryItem): number {
  return (
    compareCodePoints(a.category, b.category) || compareCodePoints(a.item, b.item) || compareCodePoints(a.unit, b.unit)
  );
}

/**
 * rules-v2 §4 (WEL-3): recomputes the whole grocery list from the menu. `checked` is carried over from
 * `previous` by item + unit; previous lines that no longer appear are dropped.
 */
export function consolidateGroceries(
  days: readonly GroceryDayInput[],
  previous: readonly GroceryItem[] = [],
): GroceryItem[] {
  const checked = new Map<string, boolean>();
  for (const entry of previous) {
    const key = lineKey(entry.item, entry.unit);
    if (!checked.has(key)) checked.set(key, entry.checked);
  }
  return [...accumulate(days).entries()]
    .map(([key, line]) => ({
      item: line.item,
      display_name: line.display_name,
      quantity: roundHalfAwayFromZero(line.total, QUANTITY_DECIMALS),
      unit: line.unit,
      category: line.category,
      checked: checked.get(key) ?? false,
      sources: sortedUnique(line.sources),
    }))
    .sort(compareLines);
}

/**
 * Parity invariant (rules-v2 §4): returns sorted unique codes `<CODE>:<item>:<unit>` with CODE one of
 * `MISSING_ITEM`, `EXTRA_ITEM`, `WRONG_QUANTITY`, `DUPLICATE_ITEM`. Quantities are compared exactly
 * against the rounded sum; a duplicated line is also quantity-checked. Empty ⇒ parity holds.
 */
export function groceryParityViolations(days: readonly GroceryDayInput[], list: readonly GroceryLine[]): string[] {
  const expected = accumulate(days);
  const seen = new Set<string>();
  const violations: string[] = [];
  for (const entry of list) {
    const key = lineKey(entry.item, entry.unit);
    const code = `${entry.item}:${entry.unit}`;
    const line = expected.get(key);
    if (seen.has(key)) violations.push(`DUPLICATE_ITEM:${code}`);
    seen.add(key);
    if (line === undefined) {
      violations.push(`EXTRA_ITEM:${code}`);
    } else if (entry.quantity !== roundHalfAwayFromZero(line.total, QUANTITY_DECIMALS)) {
      violations.push(`WRONG_QUANTITY:${code}`);
    }
  }
  for (const line of expected.values()) {
    if (!seen.has(lineKey(line.item, line.unit))) violations.push(`MISSING_ITEM:${line.item}:${line.unit}`);
  }
  return sortedUnique(violations);
}
