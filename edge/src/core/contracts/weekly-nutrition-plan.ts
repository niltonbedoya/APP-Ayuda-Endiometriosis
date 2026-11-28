import { z } from 'zod';
import { GroceryItemSchema } from './grocery-item.ts';
import { MenuDaySchema } from './menu.ts';

/**
 * Output of the `planificador` agent. The grocery list is always recomputed from `days` (SAF-4);
 * an LLM-provided list is only checked for parity, never trusted.
 */
export const WeeklyNutritionPlanSchema = z.strictObject({
  days: z.array(MenuDaySchema).max(7),
  grocery_list: z.array(GroceryItemSchema),
  seasonality_notes: z.array(z.string()),
});
export type WeeklyNutritionPlan = z.infer<typeof WeeklyNutritionPlanSchema>;
