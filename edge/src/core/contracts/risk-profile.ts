import { z } from 'zod';

/** Clinical risk factors that trigger mandatory disclaimers (SAF-5). Missing flags default to false. */
export const RiskProfileSchema = z.strictObject({
  pregnant: z.boolean().default(false),
  breastfeeding: z.boolean().default(false),
  anticoagulants: z.boolean().default(false),
});
export type RiskProfile = z.infer<typeof RiskProfileSchema>;

/** Disclaimers a supplement fact sheet must carry for the profile (rules-v1 §2.4, SAF-5). */
export const DisclaimerSchema = z.enum(['ANTICOAGULANTS', 'BREASTFEEDING', 'GENERAL_NOT_MEDICAL_ADVICE', 'PREGNANCY']);
export type Disclaimer = z.infer<typeof DisclaimerSchema>;
