import { z } from 'zod';
import { type AgentRequestType, AgentRequestTypeSchema } from './agent-request.ts';
import { AuditReportSchema } from './audit-report.ts';
import { NonBlankStringSchema } from './primitives.ts';
import { SafetyEvaluationSchema } from './safety-evaluation.ts';
import { WeeklyNutritionPlanSchema } from './weekly-nutrition-plan.ts';
import { WorkoutPrescriptionSchema } from './workout-prescription.ts';

export const AgentOutcomeSchema = z.enum(['COMPLETED', 'FALLBACK', 'EMERGENCY_REDIRECT']);
export type AgentOutcome = z.infer<typeof AgentOutcomeSchema>;

/** Why the envelope carries a deterministic message instead of (or before) an artifact. */
export const NoticeCodeSchema = z.enum(['EMERGENCY_REDIRECT', 'AUDIT_REJECTED', 'INVALID_MODEL_OUTPUT', 'PROVIDER_UNAVAILABLE']);
export type NoticeCode = z.infer<typeof NoticeCodeSchema>;

export const NoticeSchema = z.strictObject({ code: NoticeCodeSchema, message: NonBlankStringSchema });
export type Notice = z.infer<typeof NoticeSchema>;

/** The auditor verdict without its payload: the approved artifact travels once, in `result`. */
export const AuditSummarySchema = AuditReportSchema.omit({ payload: true });
export type AuditSummary = z.infer<typeof AuditSummarySchema>;

interface EnvelopeFields {
  readonly outcome: AgentOutcome;
  readonly request_type: AgentRequestType;
  readonly safety: { readonly status: string };
  readonly result?: unknown;
  readonly audit?: { readonly status: string } | undefined;
  readonly notice?: { readonly code: NoticeCode } | undefined;
  readonly provider?: string | undefined;
  readonly model?: string | undefined;
}

type Rule = readonly [path: string, holds: (envelope: EnvelopeFields) => boolean, message: string];

const SAFE: Rule = ['safety.status', (e) => e.safety.status === 'SAFE', 'must be SAFE'];
const NO_RESULT: Rule = ['result', (e) => e.result === undefined, 'must be absent'];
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
  EMERGENCY_REDIRECT: [
    ['safety.status', (e) => e.safety.status === 'EMERGENCY_REDIRECT', 'must be EMERGENCY_REDIRECT'],
    ['notice.code', (e) => e.notice?.code === 'EMERGENCY_REDIRECT', 'must be EMERGENCY_REDIRECT'],
    NO_RESULT,
    ['audit', (e) => e.audit === undefined, 'must be absent: no model was called'],
    ['provider', (e) => e.provider === undefined && e.model === undefined, 'must be absent: no model was called'],
  ],
  COMPLETED: [
    SAFE,
    ['result', (e) => e.result !== undefined, 'is required'],
    ['audit.status', (e) => e.audit?.status === 'APPROVED', 'must be APPROVED'],
    ['provider', (e) => e.provider !== undefined && e.model !== undefined, 'provider and model are required'],
    ['notice', (e) => e.notice === undefined, 'must be absent'],
  ],
  FALLBACK: [
    SAFE,
    ...FALLBACK_RESULT,
    ['notice.code', (e) => e.notice !== undefined && e.notice.code !== 'EMERGENCY_REDIRECT', 'must be a fallback code'],
  ],
};

/**
 * Response of `POST /v1/agent`. `result` is the audited artifact for `request_type` (NUTRITION_PLAN and
 * NUTRITION_REPLACE → WeeklyNutritionPlan, WORKOUT_PLAN → WorkoutPrescription, SUPPLEMENT_INFO →
 * SupplementFactSheet); the apps validate it with that contract. A NUTRITION_REPLACE fallback carries the
 * request's current plan unchanged (grocery list recomputed), or no result when that plan fails the dose
 * audit (SAF-6). A WORKOUT_PLAN fallback carries the catalog default session for the status, minus
 * pregnancy-excluded exercises (P6-S4). Raw model output never appears here (SAF-7).
 */
export const AgentResponseSchema = z
  .strictObject({
    outcome: AgentOutcomeSchema,
    request_type: AgentRequestTypeSchema,
    safety: SafetyEvaluationSchema,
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
