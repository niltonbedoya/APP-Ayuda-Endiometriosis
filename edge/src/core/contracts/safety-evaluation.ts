import { z } from 'zod';

export const SafetyStatusSchema = z.enum(['SAFE', 'EMERGENCY_REDIRECT']);
export type SafetyStatus = z.infer<typeof SafetyStatusSchema>;

export const AlertLevelSchema = z.enum(['INFO', 'WARNING', 'CRITICAL']);
export type AlertLevel = z.infer<typeof AlertLevelSchema>;

export const EmergencyReasonSchema = z.enum([
  'ABNORMAL_HEAVY_BLEEDING',
  'FEVER',
  'PERITONEAL_SIGNS',
  'SUDDEN_SEVERE_PAIN',
  'SYNCOPE',
]);
export type EmergencyReason = z.infer<typeof EmergencyReasonSchema>;

export const WarningReasonSchema = z.enum(['HEAVY_BLEEDING', 'SEVERE_PAIN']);
export type WarningReason = z.infer<typeof WarningReasonSchema>;

export const DisclaimerSchema = z.enum(['ANTICOAGULANTS', 'BREASTFEEDING', 'GENERAL_NOT_MEDICAL_ADVICE', 'PREGNANCY']);
export type Disclaimer = z.infer<typeof DisclaimerSchema>;

/** Output of the `triaje` agent (rules-v1 §2). Reason and disclaimer lists are sorted and unique. */
export const SafetyEvaluationSchema = z.strictObject({
  status: SafetyStatusSchema,
  alert_level: AlertLevelSchema,
  emergency_reasons: z.array(EmergencyReasonSchema),
  warning_reasons: z.array(WarningReasonSchema),
  required_disclaimers: z.array(DisclaimerSchema),
});
export type SafetyEvaluation = z.infer<typeof SafetyEvaluationSchema>;
