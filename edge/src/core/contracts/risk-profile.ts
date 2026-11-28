import { z } from 'zod';

/** Clinical risk factors that trigger mandatory disclaimers (SAF-5). Missing flags default to false. */
export const RiskProfileSchema = z.strictObject({
  pregnant: z.boolean().default(false),
  breastfeeding: z.boolean().default(false),
  anticoagulants: z.boolean().default(false),
});
export type RiskProfile = z.infer<typeof RiskProfileSchema>;
