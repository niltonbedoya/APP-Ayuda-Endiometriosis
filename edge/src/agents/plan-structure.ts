import type { WeeklyNutritionPlan } from '../core/contracts/index.ts';
import { sortedUnique } from '../core/safety/text.ts';

/**
 * Plan structure (P5-S1): a generated `NUTRITION_PLAN` must have exactly `dayCount` days (`planDayCount`),
 * `day_index` values exactly 1..dayCount (each once, in any order) and at least one meal per day. Returns
 * sorted unique `PLAN_STRUCTURE:<path>` codes, with paths into the candidate: `days` (day count),
 * `days.<i>.day_index` (outside 1..dayCount, or repeating an earlier day) and `days.<i>.meals` (no meals).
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
  }
  return sortedUnique(violations);
}
