import { z } from 'zod';
import { GroceryItemSchema } from './grocery-item.ts';
import { MenuDaySchema } from './menu.ts';
import { MAX_TEXT_CHARS } from './primitives.ts';

export const MAX_SEASONALITY_NOTES = 10;
/** Grocery lines; the auditor also rejects a plan whose recomputed list would exceed it. */
export const MAX_GROCERY_ITEMS = 200;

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
