import { z } from 'zod';
import { IngredientSchema } from './ingredient.ts';
import { NonBlankStringSchema } from './primitives.ts';

export const DigestiveLevelSchema = z.enum(['LOW', 'MEDIUM', 'HIGH']);
export type DigestiveLevel = z.infer<typeof DigestiveLevelSchema>;

/** Informational digestive-tolerance tags; they never block a meal on their own. */
export const DigestiveTagsSchema = z.strictObject({
  gluten: z.boolean(),
  dairy_casein: z.boolean(),
  histamine: DigestiveLevelSchema,
  legumes_lectins: z.boolean(),
  fodmap: DigestiveLevelSchema,
});
export type DigestiveTags = z.infer<typeof DigestiveTagsSchema>;

export const MealSchema = z.strictObject({
  name: NonBlankStringSchema,
  ingredients: z.array(IngredientSchema),
  microbiota_tags: z.array(NonBlankStringSchema),
  digestive_tags: DigestiveTagsSchema,
});
export type Meal = z.infer<typeof MealSchema>;

/** One day of the weekly menu. Disabled days stay in the plan but are excluded from the grocery list. */
export const MenuDaySchema = z.strictObject({
  day_index: z.int().min(1).max(7),
  enabled: z.boolean(),
  meals: z.array(MealSchema),
  batch_cooking_flag: z.boolean().optional(),
});
export type MenuDay = z.infer<typeof MenuDaySchema>;
