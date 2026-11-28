import { z } from 'zod';
import { CyclePhaseSchema } from './biological-state.ts';
import { CheckInSchema } from './check-in.ts';
import { RiskProfileSchema } from './risk-profile.ts';

/** What the app asks the edge for; each type maps to one specialist and one output contract. */
export const AgentRequestTypeSchema = z.enum(['NUTRITION_PLAN', 'WORKOUT_PLAN', 'SUPPLEMENT_INFO']);
export type AgentRequestType = z.infer<typeof AgentRequestTypeSchema>;

/** Longest free-text message the gateway accepts, in UTF-16 code units. */
export const MAX_MESSAGE_CHARS = 1000;

/**
 * Body of `POST /v1/agent` (PRIV-2): the minimum de-identified payload. Strict at every level, so names,
 * emails, birth dates, raw history or any other unknown key are rejected instead of reaching a model.
 */
export const AgentRequestSchema = z.strictObject({
  type: AgentRequestTypeSchema,
  checkin: CheckInSchema,
  profile: RiskProfileSchema.optional(),
  current_phase: CyclePhaseSchema.optional(),
  message: z.string().max(MAX_MESSAGE_CHARS).optional(),
});
export type AgentRequest = z.infer<typeof AgentRequestSchema>;
