import { z } from 'zod';

export const PainOnsetSchema = z.enum(['SUDDEN', 'GRADUAL']);
export type PainOnset = z.infer<typeof PainOnsetSchema>;

export const BleedingLevelSchema = z.enum(['NONE', 'SPOTTING', 'LIGHT', 'MODERATE', 'HEAVY', 'VERY_HEAVY']);
export type BleedingLevel = z.infer<typeof BleedingLevelSchema>;

/** Red-flag symptoms the user checks explicitly. */
export const SymptomSchema = z.enum(['FEVER', 'SYNCOPE', 'PERITONEAL_SIGNS']);
export type Symptom = z.infer<typeof SymptomSchema>;

/** Daily check-in (rules-v1 §1). `pain_onset: null` means unknown. */
export const CheckInSchema = z.strictObject({
  pain_score: z.int().min(0).max(10),
  pain_onset: PainOnsetSchema.nullable(),
  energy: z.int().min(1).max(5),
  bloating: z.int().min(0).max(3),
  bleeding_level: BleedingLevelSchema,
  symptoms: z.array(SymptomSchema),
});
export type CheckIn = z.infer<typeof CheckInSchema>;
