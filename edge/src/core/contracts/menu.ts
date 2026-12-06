import { z } from 'zod';
import { IngredientSchema } from './ingredient.ts';
import { MAX_NAME_CHARS, MAX_TEXT_CHARS, NonBlankStringSchema } from './primitives.ts';

/**
 * Plan bounds (R1): what reaches a planner prompt is bounded by the contract, not only by the request
 * body cap. Generous for a real week; an LLM artifact over them is rejected like any contract violation.
 */
export const MAX_MEALS_PER_DAY = 6;
export const MAX_INGREDIENTS_PER_MEAL = 25;
export const MAX_MICROBIOTA_TAGS = 10;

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

/** The part of the day a meal belongs to. Optional on a meal: plans stored before slots existed stay valid. */
export const MealSlotSchema = z.enum(['BREAKFAST', 'LUNCH', 'DINNER']);
export type MealSlot = z.infer<typeof MealSlotSchema>;

export const MealSchema = z.strictObject({
  name: NonBlankStringSchema.max(MAX_NAME_CHARS),
  ingredients: z.array(IngredientSchema).max(MAX_INGREDIENTS_PER_MEAL),
  microbiota_tags: z.array(NonBlankStringSchema.max(MAX_TEXT_CHARS)).max(MAX_MICROBIOTA_TAGS),
  digestive_tags: DigestiveTagsSchema,
  slot: MealSlotSchema.optional(),
});
export type Meal = z.infer<typeof MealSchema>;

/** One day of the weekly menu. Disabled days stay in the plan but are excluded from the grocery list. */
export const MenuDaySchema = z.strictObject({
  day_index: z.int().min(1).max(7),
  enabled: z.boolean(),
  meals: z.array(MealSchema).max(MAX_MEALS_PER_DAY),
  batch_cooking_flag: z.boolean().optional(),
});
export type MenuDay = z.infer<typeof MenuDaySchema>;
