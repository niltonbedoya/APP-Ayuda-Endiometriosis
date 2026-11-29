import { z } from 'zod';
import { type AgentRequestType, AgentRequestTypeSchema } from './agent-request.ts';
import { AuditReportSchema } from './audit-report.ts';
import { NonBlankStringSchema } from './primitives.ts';
import { WeeklyNutritionPlanSchema } from './weekly-nutrition-plan.ts';
import { WorkoutPrescriptionSchema } from './workout-prescription.ts';

export const AgentOutcomeSchema = z.enum(['COMPLETED', 'FALLBACK']);
export type AgentOutcome = z.infer<typeof AgentOutcomeSchema>;

/** Why the envelope carries a deterministic message instead of (or before) an artifact. */
export const NoticeCodeSchema = z.enum(['AUDIT_REJECTED', 'INVALID_MODEL_OUTPUT', 'PROVIDER_UNAVAILABLE']);
export type NoticeCode = z.infer<typeof NoticeCodeSchema>;

/**
 * WEL-1: the wellness notice code every response carries. The apps show their own localized note for it:
 * Marea is a wellness and habits tool and does not replace a health professional.
 */
export const WELLNESS_NOTICE = 'WELLNESS_V1';
export const WellnessNoticeSchema = z.literal(WELLNESS_NOTICE);
export type WellnessNotice = z.infer<typeof WellnessNoticeSchema>;

export const NoticeSchema = z.strictObject({ code: NoticeCodeSchema, message: NonBlankStringSchema });
export type Notice = z.infer<typeof NoticeSchema>;

/** The auditor verdict without its payload: the approved artifact travels once, in `result`. */
export const AuditSummarySchema = AuditReportSchema.omit({ payload: true });
export type AuditSummary = z.infer<typeof AuditSummarySchema>;

interface EnvelopeFields {
  readonly outcome: AgentOutcome;
  readonly request_type: AgentRequestType;
  readonly result?: unknown;
  readonly audit?: { readonly status: string } | undefined;
  readonly notice?: { readonly code: NoticeCode } | undefined;
  readonly provider?: string | undefined;
  readonly model?: string | undefined;
}

type Rule = readonly [path: string, holds: (envelope: EnvelopeFields) => boolean, message: string];

const isReplace = (e: EnvelopeFields): boolean => e.request_type === 'NUTRITION_REPLACE';
const isWorkout = (e: EnvelopeFields): boolean => e.request_type === 'WORKOUT_PLAN';
/**
 * A replace that cannot be completed returns the user's current plan unchanged, so nothing changes; the
 * result is absent only when that plan fails the edge's own contract or dose-language audit (SAF-6). A
 * workout fallback may carry the catalog default session for the status (P6-S4), audited like any artifact.
 */
const FALLBACK_RESULT: readonly Rule[] = [
  ['result', (e) => isReplace(e) || isWorkout(e) || e.result === undefined, 'must be absent'],
  [
    'result',
    (e) => !isReplace(e) || e.result === undefined || WeeklyNutritionPlanSchema.safeParse(e.result).success,
    'must be a WeeklyNutritionPlan for NUTRITION_REPLACE',
  ],
  [
    'result',
    (e) => !isWorkout(e) || e.result === undefined || WorkoutPrescriptionSchema.safeParse(e.result).success,
    'must be a WorkoutPrescription for WORKOUT_PLAN',
  ],
];

/** Cross-field rules per outcome; JSON Schema cannot express them, so consumers enforce them in code. */
const OUTCOME_RULES: Readonly<Record<AgentOutcome, readonly Rule[]>> = {
  COMPLETED: [
    ['result', (e) => e.result !== undefined, 'is required'],
    ['audit.status', (e) => e.audit?.status === 'APPROVED', 'must be APPROVED'],
    ['provider', (e) => e.provider !== undefined && e.model !== undefined, 'provider and model are required'],
    ['notice', (e) => e.notice === undefined, 'must be absent'],
  ],
  FALLBACK: [...FALLBACK_RESULT, ['notice', (e) => e.notice !== undefined, 'is required']],
};

/**
 * Response of `POST /v1/agent`. `result` is the audited artifact for `request_type` (NUTRITION_PLAN and
 * NUTRITION_REPLACE → WeeklyNutritionPlan, WORKOUT_PLAN → WorkoutPrescription, SUPPLEMENT_INFO →
 * SupplementFactSheet); the apps validate it with that contract. A NUTRITION_REPLACE fallback carries the
 * request's current plan unchanged (grocery list recomputed), or no result when that plan fails the dose
 * audit (SAF-6). A WORKOUT_PLAN fallback carries the catalog default session for the status, minus
 * pregnancy-excluded exercises (P6-S4). Raw model output never appears here (SAF-7). Every envelope carries
 * `wellness_notice` (WEL-1); the edge evaluates nothing the user entered.
 */
export const AgentResponseSchema = z
  .strictObject({
    outcome: AgentOutcomeSchema,
    request_type: AgentRequestTypeSchema,
    wellness_notice: WellnessNoticeSchema,
    result: z.unknown().optional(),
    audit: AuditSummarySchema.optional(),
    notice: NoticeSchema.optional(),
    provider: NonBlankStringSchema.optional(),
    model: NonBlankStringSchema.optional(),
  })
  .superRefine((envelope, ctx) => {
    for (const [path, holds, message] of OUTCOME_RULES[envelope.outcome]) {
      if (!holds(envelope)) ctx.addIssue({ code: 'custom', path: path.split('.'), message });
    }
  });
export type AgentResponse = z.infer<typeof AgentResponseSchema>;
