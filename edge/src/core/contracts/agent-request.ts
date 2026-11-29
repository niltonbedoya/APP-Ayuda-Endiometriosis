import { z } from 'zod';
import { CyclePhaseSchema } from './biological-state.ts';
import { CheckInSchema } from './check-in.ts';
import { MAX_MESSAGE_CHARS, sanitizeUserText } from './user-text.ts';
import { type WeeklyNutritionPlan, WeeklyNutritionPlanSchema } from './weekly-nutrition-plan.ts';

/**
 * What the app asks the edge for; each type maps to one specialist and one output contract.
 * `NUTRITION_REPLACE` swaps one meal of the active plan (menu consensus, Phase 5). There is no supplement
 * request type (WEL-4).
 */
export const AgentRequestTypeSchema = z.enum(['NUTRITION_PLAN', 'NUTRITION_REPLACE', 'WORKOUT_PLAN']);
export type AgentRequestType = z.infer<typeof AgentRequestTypeSchema>;

/** A weekly plan has at most 7 days, so at most 7 projected phases. */
export const MAX_PROJECTED_PHASES = 7;

/**
 * The meal a `NUTRITION_REPLACE` swaps: `day_index` is the plan day's own `day_index` (not its position),
 * `meal_index` the 0-based position in that day's `meals`.
 */
export const ReplaceTargetSchema = z.strictObject({
  day_index: z.int().min(1).max(7),
  meal_index: z.int().min(0),
});
export type ReplaceTarget = z.infer<typeof ReplaceTargetSchema>;

type Issue = readonly [path: string, message: string];

/** Cross-field rule violations of a well-formed request. JSON Schema cannot express them. */
function requestRuleIssues(request: {
  readonly type: AgentRequestType;
  readonly message?: string | undefined;
  readonly projected_phases?: unknown;
  readonly batch_cooking?: unknown;
  readonly current_plan?: WeeklyNutritionPlan | undefined;
  readonly replace_target?: ReplaceTarget | undefined;
}): Issue[] {
  const found: Issue[] = [];
  if (request.type !== 'NUTRITION_PLAN') {
    if (request.projected_phases !== undefined) found.push(['projected_phases', 'allowed only for NUTRITION_PLAN']);
    if (request.batch_cooking !== undefined) found.push(['batch_cooking', 'allowed only for NUTRITION_PLAN']);
  }
  if (request.type !== 'NUTRITION_REPLACE') {
    if (request.current_plan !== undefined) found.push(['current_plan', 'allowed only for NUTRITION_REPLACE']);
    if (request.replace_target !== undefined) found.push(['replace_target', 'allowed only for NUTRITION_REPLACE']);
    return found;
  }
  if (request.current_plan === undefined) found.push(['current_plan', 'is required for NUTRITION_REPLACE']);
  if (request.replace_target === undefined) found.push(['replace_target', 'is required for NUTRITION_REPLACE']);
  if (request.message === undefined || sanitizeUserText(request.message) === '') {
    found.push(['message', 'is required for NUTRITION_REPLACE and must not be blank after sanitizing']);
  }
  if (request.current_plan !== undefined && request.replace_target !== undefined) {
    const { day_index, meal_index } = request.replace_target;
    const days = request.current_plan.days.filter((day) => day.day_index === day_index);
    if (days.length !== 1) {
      found.push(['replace_target.day_index', 'must match exactly one day of current_plan']);
    } else if (meal_index >= (days[0]?.meals.length ?? 0)) {
      found.push(['replace_target.meal_index', 'must point at an existing meal of that day']);
    }
  }
  return found;
}

/**
 * Body of `POST /v1/agent` (PRIV-2): the minimum de-identified payload. Strict at every level, so names,
 * emails, birth dates, raw history or any other unknown key are rejected instead of reaching a model. No
 * pregnancy, breastfeeding or medication data is collected, so there is no profile key either.
 *
 * - `projected_phases` (index 0 = plan day 1) and `batch_cooking` are `NUTRITION_PLAN` options.
 * - `current_plan`, `replace_target` and a non-blank `message` are required for `NUTRITION_REPLACE` and
 *   rejected for every other type. `replace_target` must name an existing meal of `current_plan`.
 */
export const AgentRequestSchema = z
  .strictObject({
    type: AgentRequestTypeSchema,
    checkin: CheckInSchema,
    current_phase: CyclePhaseSchema.optional(),
    message: z.string().max(MAX_MESSAGE_CHARS).optional(),
    projected_phases: z.array(CyclePhaseSchema).min(1).max(MAX_PROJECTED_PHASES).optional(),
    batch_cooking: z.boolean().optional(),
    current_plan: WeeklyNutritionPlanSchema.optional(),
    replace_target: ReplaceTargetSchema.optional(),
  })
  .superRefine((request, ctx) => {
    for (const [path, message] of requestRuleIssues(request)) {
      ctx.addIssue({ code: 'custom', path: path.split('.'), message });
    }
  });
export type AgentRequest = z.infer<typeof AgentRequestSchema>;
