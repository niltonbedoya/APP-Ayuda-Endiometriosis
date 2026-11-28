import { z } from 'zod';
import { GroceryItemSchema } from './grocery-item.ts';
import { MAX_INGREDIENTS_PER_MEAL, MAX_MEALS_PER_DAY, MenuDaySchema } from './menu.ts';
import { MAX_TEXT_CHARS } from './primitives.ts';

export const MAX_SEASONALITY_NOTES = 10;
export const MAX_PLAN_DAYS = 7;
/**
 * Grocery lines: one per ingredient of the largest plan the other bounds allow, so a list recomputed
 * from any valid plan always fits (SAF-4 never turns a valid plan into a rejection).
 */
export const MAX_GROCERY_ITEMS = MAX_PLAN_DAYS * MAX_MEALS_PER_DAY * MAX_INGREDIENTS_PER_MEAL;

/**
 * Output of the `planificador` agent. The grocery list is always recomputed from `days` (SAF-4);
 * an LLM-provided list is only checked for parity, never trusted.
 */
export const WeeklyNutritionPlanSchema = z.strictObject({
  days: z.array(MenuDaySchema).max(7),
  grocery_list: z.array(GroceryItemSchema).max(MAX_GROCERY_ITEMS),
  seasonality_notes: z.array(z.string().max(MAX_TEXT_CHARS)).max(MAX_SEASONALITY_NOTES),
});
export type WeeklyNutritionPlan = z.infer<typeof WeeklyNutritionPlanSchema>;
