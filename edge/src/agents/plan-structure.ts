import type { WeeklyNutritionPlan } from '../core/contracts/index.ts';
import { sortedUnique } from '../core/safety/text.ts';

/** The slots of an enabled day, in order: three complete meals (S9). */
const DAY_SLOTS = ['BREAKFAST', 'LUNCH', 'DINNER'] as const;

/**
 * Plan structure (P5-S1, S9): a generated `NUTRITION_PLAN` must have exactly `dayCount` days (`planDayCount`),
 * `day_index` values exactly 1..dayCount (each once, in any order) and at least one meal per day. Every
 * enabled day with meals has exactly three, slotted BREAKFAST, LUNCH, DINNER in that order. Variety is asked
 * in the prompt, not enforced here: batch cooking repeats a meal on purpose. Returns sorted unique
 * `PLAN_STRUCTURE:<path>` codes, with paths into the candidate: `days` (day count), `days.<i>.day_index`
 * (outside 1..dayCount, or repeating an earlier day), `days.<i>.meals` (no meals) and `days.<i>.slots` (not
 * three meals slotted in order).
 * Empty ⇒ the structure holds. A replacement is pinned to the current plan by menu consensus instead.
 */
export function planStructureViolations(plan: WeeklyNutritionPlan, dayCount: number): string[] {
  const violations: string[] = [];
  if (plan.days.length !== dayCount) violations.push('PLAN_STRUCTURE:days');
  const seen = new Set<number>();
  for (const [i, day] of plan.days.entries()) {
    if (day.day_index > dayCount || seen.has(day.day_index)) violations.push(`PLAN_STRUCTURE:days.${i}.day_index`);
    seen.add(day.day_index);
    if (day.meals.length === 0) violations.push(`PLAN_STRUCTURE:days.${i}.meals`);
    else if (day.enabled && !(day.meals.length === DAY_SLOTS.length && DAY_SLOTS.every((slot, j) => day.meals[j]?.slot === slot))) {
      violations.push(`PLAN_STRUCTURE:days.${i}.slots`);
    }
  }
  return sortedUnique(violations);
}
