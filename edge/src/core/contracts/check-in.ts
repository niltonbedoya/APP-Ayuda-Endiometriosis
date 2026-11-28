import { z } from 'zod';

export const BleedingLevelSchema = z.enum(['NONE', 'SPOTTING', 'LIGHT', 'MODERATE', 'HEAVY', 'VERY_HEAVY']);
export type BleedingLevel = z.infer<typeof BleedingLevelSchema>;

/** Daily check-in (rules-v1 §1): the user's own entries. Nothing in it is evaluated beyond the traffic light. */
export const CheckInSchema = z.strictObject({
  pain_score: z.int().min(0).max(10),
  energy: z.int().min(1).max(5),
  bloating: z.int().min(0).max(3),
  bleeding_level: BleedingLevelSchema,
});
export type CheckIn = z.infer<typeof CheckInSchema>;
