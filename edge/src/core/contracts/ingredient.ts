import { z } from 'zod';
import { normalizeText } from '../safety/text.ts';
import { MAX_NAME_CHARS } from './primitives.ts';

/** Units an ingredient may use; `kg` and `l` are converted to `g` and `ml` in the grocery list. */
export const UnitSchema = z.enum(['g', 'kg', 'ml', 'l', 'unit', 'tbsp', 'tsp', 'clove', 'bunch', 'pinch']);
export type Unit = z.infer<typeof UnitSchema>;

export const GroceryCategorySchema = z.enum([
  'PRODUCE',
  'FRUIT',
  'FISH',
  'MEAT',
  'EGGS',
  'DAIRY',
  'DAIRY_ALT',
  'LEGUMES',
  'GRAINS',
  'NUTS',
  'SPICES',
  'PANTRY',
  'FROZEN',
  'OTHER',
]);
export type GroceryCategory = z.infer<typeof GroceryCategorySchema>;

/** Structured ingredient (rules-v1 §4) so grocery parity is machine-checkable. */
export const IngredientSchema = z.strictObject({
  name: z.string().max(MAX_NAME_CHARS).refine((name) => normalizeText(name) !== '', {
    message: 'must contain at least one letter or digit',
  }),
  quantity: z.number().positive(),
  unit: UnitSchema,
  category: GroceryCategorySchema,
});
export type Ingredient = z.infer<typeof IngredientSchema>;
