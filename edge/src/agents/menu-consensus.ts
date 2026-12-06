import type { GroceryItem, MenuDay, ReplaceTarget, WeeklyNutritionPlan } from '../core/contracts/index.ts';
import { consolidateGroceries } from '../core/safety/index.ts';
import { sortedUnique } from '../core/safety/text.ts';

/** What a `NUTRITION_REPLACE` audit compares against: the app's plan and the one meal that may change. */
export interface MenuReplacement {
  readonly current_plan: WeeklyNutritionPlan;
  readonly target: ReplaceTarget;
}

/** Deep equality of JSON values: same keys (in any order), same array order, same primitives. */
function jsonEqual(a: unknown, b: unknown): boolean {
  if (a === b) return true;
  if (typeof a !== 'object' || typeof b !== 'object' || a === null || b === null) return false;
  if (Array.isArray(a) || Array.isArray(b)) {
    return Array.isArray(a) && Array.isArray(b) && a.length === b.length && a.every((item, i) => jsonEqual(item, b[i]));
  }
  const left = Object.entries(a).filter(([, value]) => value !== undefined);
  const right = new Map(Object.entries(b).filter(([, value]) => value !== undefined));
  return left.length === right.size && left.every(([key, value]) => right.has(key) && jsonEqual(value, right.get(key)));
}

const DAY_FIELDS = ['day_index', 'enabled', 'batch_cooking_flag'] as const satisfies ReadonlyArray<keyof MenuDay>;

/**
 * Menu consensus (P5-S3): a replacement may change exactly the target meal. Every other day and meal must
 * equal `current_plan` field for field, in the same order (keys in any order), and the target meal must
 * differ. `seasonality_notes` are not compared: the auditor copies the current plan's onto the candidate.
 * Returns sorted unique `MENU_CONSENSUS:<path>` codes, with paths into the candidate: `days` (day count),
 * `days.<i>.<field>` (`day_index`, `enabled`, `batch_cooking_flag`), `days.<i>.meals` (meal count), `days.<i>.meals.<j>` (a changed meal outside the target) and
 * `days.<i>.meals.<j>.unchanged` (the target meal was not replaced) and `days.<i>.meals.<j>.slot` (the replacement changed the slot of a slotted target). Empty ⇒ consensus holds.
 */
export function menuConsensusViolations(replacement: MenuReplacement, candidate: WeeklyNutritionPlan): string[] {
  const { current_plan: current, target } = replacement;
  // `AgentRequest` guarantees an existing target; without one no candidate can reach consensus.
  const targetDays = current.days.filter((day) => day.day_index === target.day_index);
  if (targetDays.length !== 1 || target.meal_index >= (targetDays[0]?.meals.length ?? 0)) {
    return ['MENU_CONSENSUS:replace_target'];
  }
  const violations: string[] = [];
  if (candidate.days.length !== current.days.length) return ['MENU_CONSENSUS:days'];
  for (const [i, before] of current.days.entries()) {
    const after = candidate.days[i];
    if (after === undefined) continue;
    for (const field of DAY_FIELDS) {
      if (before[field] !== after[field]) violations.push(`MENU_CONSENSUS:days.${i}.${field}`);
    }
    if (before.meals.length !== after.meals.length) {
      violations.push(`MENU_CONSENSUS:days.${i}.meals`);
      continue;
    }
    const isTargetDay = before.day_index === target.day_index;
    for (const [j, meal] of before.meals.entries()) {
      const same = jsonEqual(meal, after.meals[j]);
      if (isTargetDay && j === target.meal_index) {
        if (same) violations.push(`MENU_CONSENSUS:days.${i}.meals.${j}.unchanged`);
        // S9: the replacement keeps the slot of the meal it replaces (a slotless stored meal stays free).
        if (meal.slot !== undefined && after.meals[j]?.slot !== meal.slot) violations.push(`MENU_CONSENSUS:days.${i}.meals.${j}.slot`);
      } else if (!same) {
        violations.push(`MENU_CONSENSUS:days.${i}.meals.${j}`);
      }
    }
  }
  return sortedUnique(violations);
}

/**
 * WEL-3: the plan with its grocery list recomputed from its days. `previous` (the app's list) only
 * carries `checked` over, by item + unit; an LLM-provided list is never kept.
 */
export function withRecomputedGroceries(plan: WeeklyNutritionPlan, previous: readonly GroceryItem[] = []): WeeklyNutritionPlan {
  return { ...plan, grocery_list: consolidateGroceries(plan.days, previous) };
}
