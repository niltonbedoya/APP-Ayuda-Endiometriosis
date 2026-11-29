import { z } from 'zod';

export const FlowLevelSchema = z.enum(['NONE', 'SPOTTING', 'LIGHT', 'MODERATE', 'HEAVY', 'VERY_HEAVY']);
export type FlowLevel = z.infer<typeof FlowLevelSchema>;

/** Daily check-in (rules-v2 §1): the user's own entries. Nothing in it is evaluated beyond the traffic light. */
export const CheckInSchema = z.strictObject({
  discomfort: z.int().min(0).max(10),
  energy: z.int().min(1).max(5),
  bloating: z.int().min(0).max(3),
  flow_level: FlowLevelSchema,
});
export type CheckIn = z.infer<typeof CheckInSchema>;
