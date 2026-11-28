import { z } from 'zod';
import { NonBlankStringSchema } from './primitives.ts';

export const EvidenceLevelSchema = z.enum(['HIGH', 'MODERATE', 'PRELIMINARY']);
export type EvidenceLevel = z.infer<typeof EvidenceLevelSchema>;

/**
 * Output of the `fitoterapista` agent: informational only. Dose-language checks (SAF-6) belong to the
 * auditor, not to this schema.
 */
export const SupplementFactSheetSchema = z.strictObject({
  compound: NonBlankStringSchema,
  biological_target: z.string(),
  evidence_level: EvidenceLevelSchema,
  suggested_bioavailability_notes: z.string(),
  warnings: z.array(z.string()),
  mandatory_disclaimer: NonBlankStringSchema,
});
export type SupplementFactSheet = z.infer<typeof SupplementFactSheetSchema>;
