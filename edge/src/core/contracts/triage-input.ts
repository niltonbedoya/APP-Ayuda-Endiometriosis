import { z } from 'zod';
import { CheckInSchema } from './check-in.ts';
import { RiskProfileSchema } from './risk-profile.ts';

/** Input of the `triaje` agent: check-in, optional risk profile and optional free-text message (Spanish). */
export const TriageInputSchema = z.strictObject({
  checkin: CheckInSchema,
  profile: RiskProfileSchema.optional(),
  message: z.string().optional(),
});
export type TriageInput = z.infer<typeof TriageInputSchema>;
