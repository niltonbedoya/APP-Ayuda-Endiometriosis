import { z } from 'zod';
import { GroceryCategorySchema } from './ingredient.ts';
import { NonBlankStringSchema } from './primitives.ts';

/** Units after conversion: mass in `g`, volume in `ml`, the rest unchanged. */
export const BaseUnitSchema = z.enum(['g', 'ml', 'unit', 'tbsp', 'tsp', 'clove', 'bunch', 'pinch']);
export type BaseUnit = z.infer<typeof BaseUnitSchema>;

/**
 * One consolidated grocery line (rules-v2 §4). `item` (normalized name) plus `unit` is the line key.
 * `quantity` may be 0 because a tiny total rounds to 0 at 2 decimals.
 */
export const GroceryItemSchema = z.strictObject({
  item: NonBlankStringSchema,
  display_name: NonBlankStringSchema,
  quantity: z.number().min(0),
  unit: BaseUnitSchema,
  category: GroceryCategorySchema,
  checked: z.boolean(),
  sources: z.array(NonBlankStringSchema),
});
export type GroceryItem = z.infer<typeof GroceryItemSchema>;
